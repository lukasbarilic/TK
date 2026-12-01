package sk.therasuite.pricing.application;

import static sk.therasuite.pricing.application.AdminSupport.invalid;
import static sk.therasuite.pricing.application.AdminSupport.requireUnique;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.AgeGroup;
import sk.therasuite.pricing.infrastructure.AgeGroupRepository;
import sk.therasuite.pricing.infrastructure.PricingAdminQueries;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.application.ApiException;

/** Vekové skupiny v dokončených rokoch k príchodu (docs/HLD-cenotvorba.md kap. 4 a 8). */
@Service
public class AgeGroupService {

  public record AgeGroupView(String code, String name, int ageFrom, Integer ageTo) {}

  /** Skupina sa identifikuje kódom: známy kód sa upraví, nový založí, neuvedený zmaže. */
  public record AgeGroupCommand(
      @NotBlank @Size(max = 30) String code,
      @NotBlank @Size(max = 200) String name,
      @NotNull @Min(0) Integer ageFrom,
      @Min(0) Integer ageTo) {}

  private final AgeGroupRepository groups;
  private final PricingAdminQueries queries;
  private final PermissionChecker permissions;

  public AgeGroupService(
      AgeGroupRepository groups, PricingAdminQueries queries, PermissionChecker permissions) {
    this.groups = groups;
    this.queries = queries;
    this.permissions = permissions;
  }

  @Transactional(readOnly = true)
  public List<AgeGroupView> list() {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    return groups.findAllByOrderByAgeFromAscIdAsc().stream().map(AgeGroupService::view).toList();
  }

  @AuditedOperation(operation = "AGE_GROUPS_EDIT")
  @Transactional
  public List<AgeGroupView> put(List<AgeGroupCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    requireUnique(cmds, c -> c.code().strip(), "Kód vekovej skupiny");
    for (AgeGroupCommand c : cmds) {
      if (c.ageTo() != null && c.ageTo() < c.ageFrom()) {
        throw invalid("Veková skupina " + c.code() + ": horná hranica je pod dolnou.");
      }
    }
    List<AgeGroup> existing = groups.findAll();
    Map<String, AgeGroup> byCode = new HashMap<>();
    existing.forEach(g -> byCode.put(g.getCode(), g));
    Set<String> wanted = cmds.stream().map(c -> c.code().strip()).collect(Collectors.toSet());
    List<AgeGroup> removed = existing.stream().filter(g -> !wanted.contains(g.getCode())).toList();
    for (AgeGroup g : removed) {
      if (queries.ageGroupUsed(g.getCode())) {
        throw new ApiException(
            HttpStatus.CONFLICT,
            "AGE_GROUP_IN_USE",
            "Vekovú skupinu " + g.getCode() + " používa cenník, nemožno ju zmazať.");
      }
    }
    groups.deleteAll(removed);
    groups.flush();
    for (AgeGroupCommand c : cmds) {
      AgeGroup g = byCode.get(c.code().strip());
      if (g == null) {
        groups.save(new AgeGroup(c.code().strip(), c.name().strip(), c.ageFrom(), c.ageTo()));
      } else {
        g.apply(g.getCode(), c.name().strip(), c.ageFrom(), c.ageTo());
      }
    }
    groups.flush();
    return list();
  }

  private static AgeGroupView view(AgeGroup g) {
    return new AgeGroupView(g.getCode(), g.getName(), g.getAgeFrom(), g.getAgeTo());
  }
}
