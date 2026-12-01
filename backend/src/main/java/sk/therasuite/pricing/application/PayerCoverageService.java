package sk.therasuite.pricing.application;

import static sk.therasuite.pricing.application.AdminSupport.invalid;
import static sk.therasuite.pricing.application.AdminSupport.notFound;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.PackageRepository;
import sk.therasuite.pricing.infrastructure.PayerCoverage;
import sk.therasuite.pricing.infrastructure.PayerCoverageRepository;
import sk.therasuite.pricing.infrastructure.PricePackage;
import sk.therasuite.pricing.infrastructure.PricingAdminQueries;
import sk.therasuite.shared.AuditedOperation;

/** Zmluvné úhrady platiteľa za noc hradeného balíka (docs/HLD-cenotvorba.md kap. 4 a 8). */
@Service
public class PayerCoverageService {

  public record CoverageView(
      long id,
      long packageId,
      long roomCategoryId,
      LocalDate validFrom,
      LocalDate validTo,
      BigDecimal amountPerNight) {}

  public record CoverageCommand(
      Long id,
      @NotNull Long packageId,
      @NotNull Long roomCategoryId,
      @NotNull LocalDate validFrom,
      LocalDate validTo,
      @NotNull @DecimalMin("0") @DecimalMax("9999999999.99") BigDecimal amountPerNight) {}

  private final PayerCoverageRepository coverages;
  private final PackageRepository packages;
  private final PricingAdminQueries queries;
  private final PermissionChecker permissions;

  public PayerCoverageService(
      PayerCoverageRepository coverages,
      PackageRepository packages,
      PricingAdminQueries queries,
      PermissionChecker permissions) {
    this.coverages = coverages;
    this.packages = packages;
    this.queries = queries;
    this.permissions = permissions;
  }

  @Transactional(readOnly = true)
  public List<CoverageView> get(long payerId) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    requirePayer(payerId);
    return coverages.findByPayerIdOrderById(payerId).stream()
        .map(PayerCoverageService::view)
        .toList();
  }

  /** Nahradí úhrady platiteľa (položka s {@code id} sa upraví, bez {@code id} sa založí). */
  @AuditedOperation(operation = "PAYER_COVERAGE_EDIT")
  @Transactional
  public List<CoverageView> put(long payerId, List<CoverageCommand> cmds) {
    permissions.require(Permissions.PRICE_LIST_EDIT);
    requirePayer(payerId);
    for (CoverageCommand c : cmds) {
      if (c.validTo() != null && !c.validTo().isAfter(c.validFrom())) {
        throw invalid("Koniec platnosti úhrady musí byť po jej začiatku.");
      }
      PricePackage pkg =
          packages
              .findById(c.packageId())
              .orElseThrow(() -> invalid("Balík " + c.packageId() + " neexistuje."));
      if (!"COVERED".equals(pkg.getKind())) {
        throw invalid(
            "Úhradu možno viazať len na hradený balík (druh COVERED): " + pkg.getCode() + ".");
      }
      if (!queries.roomCategoryExists(c.roomCategoryId())) {
        throw invalid("Kategória izby " + c.roomCategoryId() + " neexistuje.");
      }
    }
    for (int i = 0; i < cmds.size(); i++) {
      for (int j = i + 1; j < cmds.size(); j++) {
        CoverageCommand a = cmds.get(i);
        CoverageCommand b = cmds.get(j);
        if (a.packageId().equals(b.packageId())
            && a.roomCategoryId().equals(b.roomCategoryId())
            && (a.validTo() == null || b.validFrom().isBefore(a.validTo()))
            && (b.validTo() == null || a.validFrom().isBefore(b.validTo()))) {
          throw invalid(
              "Úhrady pre balík "
                  + a.packageId()
                  + " a kategóriu "
                  + a.roomCategoryId()
                  + " sa prekrývajú v čase.");
        }
      }
    }
    return AdminSupport.sync(
            coverages.findByPayerIdOrderById(payerId),
            cmds,
            CoverageCommand::id,
            c ->
                new PayerCoverage(
                    payerId,
                    c.packageId(),
                    c.roomCategoryId(),
                    c.validFrom(),
                    c.validTo(),
                    c.amountPerNight()),
            (e, c) ->
                e.apply(
                    payerId,
                    c.packageId(),
                    c.roomCategoryId(),
                    c.validFrom(),
                    c.validTo(),
                    c.amountPerNight()),
            coverages)
        .stream()
        .map(PayerCoverageService::view)
        .toList();
  }

  private void requirePayer(long payerId) {
    String type = queries.payerType(payerId);
    if (type == null) {
      throw notFound("Platiteľ neexistuje.");
    }
    if ("SELF".equals(type)) {
      throw invalid("Úhradu môže mať len poisťovňa alebo firma.");
    }
  }

  private static CoverageView view(PayerCoverage c) {
    return new CoverageView(
        c.getId(),
        c.getPackageId(),
        c.getRoomCategoryId(),
        c.getValidFrom(),
        c.getValidTo(),
        c.getAmountPerNight());
  }
}
