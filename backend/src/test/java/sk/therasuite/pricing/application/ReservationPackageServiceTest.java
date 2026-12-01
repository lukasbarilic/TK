package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.application.ReservationPackageService.PackageItem;
import sk.therasuite.pricing.application.ReservationPackageService.PackagesCommand;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.CardRow;
import sk.therasuite.pricing.infrastructure.ReservationPackage;
import sk.therasuite.pricing.infrastructure.ReservationPackageRepository;
import sk.therasuite.shared.application.ApiException;

class ReservationPackageServiceTest {

  private static final LocalDate D1 = LocalDate.of(2031, 3, 1);
  private static final LocalDate D2 = LocalDate.of(2031, 3, 8);

  private final ReservationPackageRepository repo = mock(ReservationPackageRepository.class);
  private final PriceInputQueries inputs = mock(PriceInputQueries.class);
  private final ReservationPriceService prices = mock(ReservationPriceService.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private ReservationPackageService service;

  @BeforeEach
  void setUp() {
    service = new ReservationPackageService(repo, inputs, prices, permissions);
    when(inputs.card(1))
        .thenReturn(new CardRow(1, "RESERVED", D1, D2, 1, 1, null, false, false, false, D1));
    when(inputs.packageActive(10)).thenReturn(true);
    when(inputs.guestClientId(1, 5)).thenReturn(77L);
    when(inputs.guestClientId(1, 6)).thenReturn(null);
  }

  private static PackagesCommand cmd(PackageItem... items) {
    return new PackagesCommand(List.of(items));
  }

  @Test
  void listRequiresPermissionAndMapsRows() {
    when(repo.findByReservationIdOrderById(1L))
        .thenReturn(List.of(new ReservationPackage(1L, null, 10L, D1, D2, "AUTO")));

    var list = service.list(1);

    assertThat(list).singleElement().satisfies(p -> assertThat(p.source()).isEqualTo("AUTO"));
    verify(permissions).require(Permissions.PRICE_EDIT);
  }

  @Test
  void unknownCardIsNotFound() {
    assertThatThrownBy(() -> service.list(2)).isInstanceOf(ApiException.class);
  }

  @Test
  void replaceConfirmsSuggestedKeepsMatchingAddsNewAndRemovesOthers() {
    var suggested = new ReservationPackage(1L, null, 10L, D1, D2, "AUTO");
    var stale = new ReservationPackage(1L, null, 11L, D1, D2, "MANUAL");
    when(repo.findByReservationIdOrderById(1L)).thenReturn(List.of(suggested, stale));

    service.replace(
        1, cmd(new PackageItem(null, 10L, D1, D2), new PackageItem(5L, 10L, D1, D1.plusDays(2))));

    assertThat(suggested.getSource()).isEqualTo("MANUAL");
    verify(repo).deleteAll(List.of(stale));
    verify(repo).save(any(ReservationPackage.class));
    verify(prices).recalculate(1);
  }

  @Test
  void replaceRejectsPeriodOutsideCardInactivePackageAndUnknownGuest() {
    assertThatThrownBy(() -> service.replace(1, cmd(new PackageItem(null, 10L, D1.minusDays(1), D2))))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.replace(1, cmd(new PackageItem(null, 10L, D2, D1))))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.replace(1, cmd(new PackageItem(null, 99L, D1, D2))))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.replace(1, cmd(new PackageItem(6L, 10L, D1, D2))))
        .isInstanceOf(ApiException.class);
    verify(repo, never()).deleteAll(any());
    verify(prices, never()).recalculate(1);
  }
}
