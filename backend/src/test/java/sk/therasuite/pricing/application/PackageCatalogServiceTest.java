package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.application.PackageCatalogService.CatalogPackageView;
import sk.therasuite.pricing.infrastructure.PackageRepository;
import sk.therasuite.pricing.infrastructure.PricePackage;

class PackageCatalogServiceTest {

  private final PackageRepository repo = mock(PackageRepository.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private final PackageCatalogService service = new PackageCatalogService(repo, permissions);

  private static PricePackage pkg(String code, String kind, String addonType) {
    PricePackage p = new PricePackage(code, "Názov " + code, "NONE", 0, 3, 7, kind, addonType, true);
    ReflectionTestUtils.setField(p, "id", 5L);
    return p;
  }

  @Test
  void mapsActivePackagesAndHidesAddonTypeForNonAddon() {
    when(permissions.hasAny(Permissions.PRICE_VIEW)).thenReturn(true);
    when(repo.findAllByActiveTrueOrderByKindAscNameAsc())
        .thenReturn(List.of(pkg("A", "ADDON", "UPGRADE"), pkg("S", "STANDARD", "OTHER")));

    List<CatalogPackageView> result = service.activePackages();

    assertThat(result).extracting(CatalogPackageView::code).containsExactly("A", "S");
    assertThat(result.get(0).addonType()).isEqualTo("UPGRADE");
    assertThat(result.get(1).addonType()).isNull();
    assertThat(result.get(1).minNights()).isEqualTo(3);
    assertThat(result.get(1).maxNights()).isEqualTo(7);
  }

  @Test
  void priceEditAloneIsEnough() {
    when(permissions.hasAny(Permissions.PRICE_VIEW)).thenReturn(false);
    when(repo.findAllByActiveTrueOrderByKindAscNameAsc()).thenReturn(List.of());

    assertThat(service.activePackages()).isEmpty();
    verify(permissions).require(Permissions.PRICE_EDIT);
  }

  @Test
  void deniedWithoutViewAndEdit() {
    when(permissions.hasAny(Permissions.PRICE_VIEW)).thenReturn(false);
    doThrow(new AccessDeniedException("x")).when(permissions).require(Permissions.PRICE_EDIT);

    assertThatThrownBy(service::activePackages).isInstanceOf(AccessDeniedException.class);
  }
}
