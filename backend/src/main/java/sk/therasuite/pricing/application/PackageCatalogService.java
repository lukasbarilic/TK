package sk.therasuite.pricing.application;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.PackageRepository;

/**
 * Read-only katalóg aktívnych balíkov pre recepciu (docs/HLD-cenotvorba.md kap. 8). Bez cien,
 * rozpisu služieb a poisťovní; stačí {@code PRICE_VIEW} alebo {@code PRICE_EDIT}.
 */
@Service
public class PackageCatalogService {

  /** Balík v katalógu; {@code addonType} je {@code null} pre iné než {@code ADDON}. */
  public record CatalogPackageView(
      long id,
      String code,
      String name,
      String kind,
      String addonType,
      Integer minNights,
      Integer maxNights) {}

  private final PackageRepository packages;
  private final PermissionChecker permissions;

  public PackageCatalogService(PackageRepository packages, PermissionChecker permissions) {
    this.packages = packages;
    this.permissions = permissions;
  }

  @Transactional(readOnly = true)
  public List<CatalogPackageView> activePackages() {
    if (!permissions.hasAny(Permissions.PRICE_VIEW)) {
      permissions.require(Permissions.PRICE_EDIT);
    }
    return packages.findAllByActiveTrueOrderByKindAscNameAsc().stream()
        .map(
            p ->
                new CatalogPackageView(
                    p.getId(),
                    p.getCode(),
                    p.getName(),
                    p.getKind(),
                    "ADDON".equals(p.getKind()) ? p.getAddonType() : null,
                    p.getMinNights(),
                    p.getMaxNights()))
        .toList();
  }
}
