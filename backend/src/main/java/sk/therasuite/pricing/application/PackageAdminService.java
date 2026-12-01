package sk.therasuite.pricing.application;

import static sk.therasuite.pricing.application.AdminSupport.blankToNull;
import static sk.therasuite.pricing.application.AdminSupport.invalid;
import static sk.therasuite.pricing.application.AdminSupport.notFound;
import static sk.therasuite.pricing.application.AdminSupport.requireUnique;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.PackageItem;
import sk.therasuite.pricing.infrastructure.PackageItemRepository;
import sk.therasuite.pricing.infrastructure.PackageRepository;
import sk.therasuite.pricing.infrastructure.PricePackage;
import sk.therasuite.pricing.infrastructure.PricingAdminQueries;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.application.ApiException;

/** Správa balíkov a ich služieb (docs/HLD-cenotvorba.md kap. 4 a 8). */
@Service
public class PackageAdminService {

  public record PackageView(
      long id,
      String code,
      String name,
      String boardType,
      int proceduresPerDay,
      Integer minNights,
      Integer maxNights,
      String kind,
      String addonType,
      boolean active,
      long version) {}

  public record CreatePackageCommand(
      @NotBlank @Size(max = 30) String code,
      @NotBlank @Size(max = 200) String name,
      @Pattern(regexp = "NONE|BB|HB|FB") String boardType,
      @Min(0) Integer proceduresPerDay,
      @Min(1) Integer minNights,
      Integer maxNights,
      @Pattern(regexp = "STANDARD|COVERED|ADDON") String kind,
      @Pattern(regexp = "UPGRADE|EXCLUSIVE_USE|OTHER") String addonType,
      Boolean active) {}

  /** Čiastočná zmena; neuvedené pole ostáva nezmenené, kód sa nemení. */
  public record PatchPackageCommand(
      @Size(min = 1, max = 200) String name,
      @Pattern(regexp = "NONE|BB|HB|FB") String boardType,
      @Min(0) Integer proceduresPerDay,
      @Min(1) Integer minNights,
      Integer maxNights,
      @Pattern(regexp = "STANDARD|COVERED|ADDON") String kind,
      @Pattern(regexp = "UPGRADE|EXCLUSIVE_USE|OTHER") String addonType,
      Boolean active) {}

  public record ItemView(
      long id,
      String serviceCode,
      String name,
      String part,
      BigDecimal allocatedAmount,
      BigDecimal vatRate,
      String unit,
      String frequency,
      int quantity) {}

  public record ItemCommand(
      Long id,
      @NotBlank @Size(max = 30) String serviceCode,
      @NotBlank @Size(max = 200) String name,
      @NotNull @Pattern(regexp = "ACCOMMODATION|FOOD|SERVICES") String part,
      @NotNull @DecimalMin("0") @DecimalMax("9999999999.99") BigDecimal allocatedAmount,
      @NotNull @DecimalMin("0") @DecimalMax("999.99") BigDecimal vatRate,
      @NotNull @Pattern(regexp = "PER_PERSON|PER_ROOM") String unit,
      @NotNull @Pattern(regexp = "PER_NIGHT|PER_STAY|PER_WEEK") String frequency,
      @Min(1) Integer quantity) {}

  private final PackageRepository packages;
  private final PackageItemRepository items;
  private final PricingAdminQueries queries;
  private final PermissionChecker permissions;

  public PackageAdminService(
      PackageRepository packages,
      PackageItemRepository items,
      PricingAdminQueries queries,
      PermissionChecker permissions) {
    this.packages = packages;
    this.items = items;
    this.queries = queries;
    this.permissions = permissions;
  }

  @Transactional(readOnly = true)
  public List<PackageView> list() {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    return packages.findAllByOrderByCodeAsc().stream().map(PackageAdminService::view).toList();
  }

  @Transactional(readOnly = true)
  public PackageView get(long id) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    return view(find(id));
  }

  @AuditedOperation(operation = "PACKAGE_CREATE")
  @Transactional
  public PackageView create(CreatePackageCommand cmd) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    String kind = cmd.kind() == null ? "STANDARD" : cmd.kind();
    PricePackage created =
        new PricePackage(
            cmd.code().strip(),
            cmd.name().strip(),
            cmd.boardType() == null ? "NONE" : cmd.boardType(),
            cmd.proceduresPerDay() == null ? 0 : cmd.proceduresPerDay(),
            cmd.minNights(),
            cmd.maxNights(),
            kind,
            blankToNull(cmd.addonType()),
            cmd.active() == null || cmd.active());
    requireConsistent(created);
    try {
      return view(packages.saveAndFlush(created));
    } catch (DataIntegrityViolationException e) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "PACKAGE_CODE_EXISTS",
          "Balík s kódom " + created.getCode() + " už existuje.");
    }
  }

  @AuditedOperation(operation = "PACKAGE_UPDATE")
  @Transactional
  public PackageView update(long id, PatchPackageCommand cmd) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    PricePackage p = find(id);
    String kind = cmd.kind() == null ? p.getKind() : cmd.kind();
    String addonType = cmd.addonType() == null ? p.getAddonType() : cmd.addonType();
    if (!"ADDON".equals(kind)) {
      addonType = null;
    }
    PricePackage next =
        new PricePackage(
            p.getCode(),
            cmd.name() == null ? p.getName() : cmd.name().strip(),
            cmd.boardType() == null ? p.getBoardType() : cmd.boardType(),
            cmd.proceduresPerDay() == null ? p.getProceduresPerDay() : cmd.proceduresPerDay(),
            cmd.minNights() == null ? p.getMinNights() : cmd.minNights(),
            cmd.maxNights() == null ? p.getMaxNights() : cmd.maxNights(),
            kind,
            addonType,
            cmd.active() == null ? p.isActive() : cmd.active());
    requireConsistent(next);
    boolean pricingChange =
        !Objects.equals(next.getMinNights(), p.getMinNights())
            || !Objects.equals(next.getMaxNights(), p.getMaxNights())
            || !next.getKind().equals(p.getKind());
    if (pricingChange && queries.packageUsedInActiveList(id)) {
      throw inActiveList();
    }
    p.apply(
        next.getCode(),
        next.getName(),
        next.getBoardType(),
        next.getProceduresPerDay(),
        next.getMinNights(),
        next.getMaxNights(),
        next.getKind(),
        next.getAddonType(),
        next.isActive());
    return view(packages.saveAndFlush(p));
  }

  @Transactional(readOnly = true)
  public List<ItemView> items(long packageId) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    find(packageId);
    return items.findByPackageIdOrderById(packageId).stream()
        .map(PackageAdminService::view)
        .toList();
  }

  /**
   * Nahradí služby balíka (položka s {@code id} sa upraví, bez {@code id} sa založí, neuvedené sa
   * zmažú). Balík použitý v aktívnom cenníku sa nemení, lebo by sa spätne zmenil jeho rozpis.
   */
  @AuditedOperation(operation = "PACKAGE_ITEMS_EDIT")
  @Transactional
  public List<ItemView> putItems(long packageId, List<ItemCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    find(packageId);
    requireUnique(cmds, c -> c.serviceCode().strip(), "Kód služby");
    if (queries.packageUsedInActiveList(packageId)) {
      throw inActiveList();
    }
    return AdminSupport.sync(
            items.findByPackageIdOrderById(packageId),
            cmds,
            ItemCommand::id,
            c ->
                new PackageItem(
                    packageId,
                    c.serviceCode().strip(),
                    c.name().strip(),
                    c.part(),
                    c.allocatedAmount(),
                    c.vatRate(),
                    c.unit(),
                    c.frequency(),
                    quantity(c)),
            (e, c) ->
                e.apply(
                    packageId,
                    c.serviceCode().strip(),
                    c.name().strip(),
                    c.part(),
                    c.allocatedAmount(),
                    c.vatRate(),
                    c.unit(),
                    c.frequency(),
                    quantity(c)),
            items)
        .stream()
        .map(PackageAdminService::view)
        .toList();
  }

  private static int quantity(ItemCommand c) {
    return c.quantity() == null ? 1 : c.quantity();
  }

  private static ApiException inActiveList() {
    return new ApiException(
        HttpStatus.CONFLICT,
        "PACKAGE_IN_ACTIVE_LIST",
        "Balík je použitý v aktívnom cenníku a jeho služby ani dĺžka pobytu sa nemenia."
            + " Založte nový balík a použite ho v kópii cenníka.");
  }

  private static void requireConsistent(PricePackage p) {
    if (p.getMinNights() != null
        && p.getMaxNights() != null
        && p.getMaxNights() < p.getMinNights()) {
      throw invalid("Maximálny počet nocí nesmie byť menší než minimálny.");
    }
    if (p.getAddonType() != null && !"ADDON".equals(p.getKind())) {
      throw invalid("Typ doplnkového balíka možno zadať len pri druhu ADDON.");
    }
  }

  private PricePackage find(long id) {
    return packages.findById(id).orElseThrow(() -> notFound("Balík neexistuje."));
  }

  private static PackageView view(PricePackage p) {
    return new PackageView(
        p.getId(),
        p.getCode(),
        p.getName(),
        p.getBoardType(),
        p.getProceduresPerDay(),
        p.getMinNights(),
        p.getMaxNights(),
        p.getKind(),
        p.getAddonType(),
        p.isActive(),
        p.getVersion());
  }

  private static ItemView view(PackageItem i) {
    return new ItemView(
        i.getId(),
        i.getServiceCode(),
        i.getName(),
        i.getPart(),
        i.getAllocatedAmount(),
        i.getVatRate(),
        i.getUnit(),
        i.getFrequency(),
        i.getQuantity());
  }
}
