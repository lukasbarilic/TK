package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.application.GuestCoverageService.CoverageCommand;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.ReservationGuestCoverage;
import sk.therasuite.pricing.infrastructure.ReservationGuestCoverageRepository;
import sk.therasuite.shared.application.ApiException;

class GuestCoverageServiceTest {

  private static final LocalDate FROM = LocalDate.of(2031, 3, 1);
  private static final LocalDate TO = LocalDate.of(2031, 3, 8);

  private final ReservationGuestCoverageRepository repo =
      mock(ReservationGuestCoverageRepository.class);
  private final PriceInputQueries inputs = mock(PriceInputQueries.class);
  private final ReservationPriceService prices = mock(ReservationPriceService.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private GuestCoverageService service;

  @BeforeEach
  void setUp() {
    service = new GuestCoverageService(repo, inputs, prices, permissions);
    when(inputs.guestClientId(1, 5)).thenReturn(77L);
    when(inputs.guestClientId(1, 6)).thenReturn(null);
    when(inputs.payerType(9)).thenReturn("INSURER");
    when(inputs.payerType(2)).thenReturn("SELF");
  }

  private static ApiException thrown(Runnable r) {
    return (ApiException)
        assertThatThrownBy(r::run).isInstanceOf(ApiException.class).actual();
  }

  @Test
  void getReturnsCoverageAndClientIdForAudit() {
    when(repo.findByReservationGuestIdOrderById(5L))
        .thenReturn(List.of(new ReservationGuestCoverage(5L, 9L, "XX-1", FROM, TO)));

    var result = service.get(1, 5);

    assertThat(result.value().payerId()).isEqualTo(9);
    assertThat(result.value().approvalNo()).isEqualTo("XX-1");
    assertThat(result.clientIds()).containsExactly(77L);
    verify(permissions).require(Permissions.PRICE_EDIT);
  }

  @Test
  void getWithoutCoverageIsNotFound() {
    when(repo.findByReservationGuestIdOrderById(5L)).thenReturn(List.of());

    assertThat(thrown(() -> service.get(1, 5)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void unknownGuestIsNotFound() {
    assertThat(thrown(() -> service.get(1, 6)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void missingPermissionStopsBeforeAnyWork() {
    doThrow(new AccessDeniedException("x")).when(permissions).require(Permissions.PRICE_EDIT);

    assertThatThrownBy(() -> service.put(1, 5, new CoverageCommand(9L, null, FROM, TO)))
        .isInstanceOf(AccessDeniedException.class);
    verify(repo, never()).save(any());
  }

  @Test
  void putCreatesCoverageAndRecalculates() {
    when(repo.findByReservationGuestIdOrderById(5L)).thenReturn(List.of());
    when(repo.save(any())).thenAnswer(i -> i.getArgument(0));

    var view = service.put(1, 5, new CoverageCommand(9L, "  ", FROM, TO));

    assertThat(view.approvalNo()).isNull();
    assertThat(view.dateTo()).isEqualTo(TO);
    verify(prices).recalculate(1);
  }

  @Test
  void putReplacesExistingCoverageAndDropsDuplicates() {
    var first = new ReservationGuestCoverage(5L, 9L, null, FROM, TO);
    var extra = new ReservationGuestCoverage(5L, 3L, null, FROM, TO);
    when(repo.findByReservationGuestIdOrderById(5L)).thenReturn(List.of(first, extra));

    var view = service.put(1, 5, new CoverageCommand(9L, "A-2", FROM, TO.minusDays(1)));

    assertThat(first.getApprovalNo()).isEqualTo("A-2");
    assertThat(view.dateTo()).isEqualTo(TO.minusDays(1));
    verify(repo).deleteAll(List.of(extra));
  }

  @Test
  void putRejectsInvalidPeriodAndSelfPayer() {
    assertThat(thrown(() -> service.put(1, 5, new CoverageCommand(9L, null, TO, FROM))).getCode())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(thrown(() -> service.put(1, 5, new CoverageCommand(2L, null, FROM, TO))).getCode())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(thrown(() -> service.put(1, 5, new CoverageCommand(404L, null, FROM, TO))).getCode())
        .isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void lockedPriceBlocksChange() {
    doThrow(new ApiException(HttpStatus.CONFLICT, "PRICE_LOCKED", "x"))
        .when(prices)
        .requireUnlocked(1);

    assertThat(thrown(() -> service.put(1, 5, new CoverageCommand(9L, null, FROM, TO))).getCode())
        .isEqualTo("PRICE_LOCKED");
    assertThat(thrown(() -> service.delete(1, 5)).getCode()).isEqualTo("PRICE_LOCKED");
  }

  @Test
  void deleteRemovesCoverageAndRecalculates() {
    var c = new ReservationGuestCoverage(5L, 9L, null, FROM, TO);
    when(repo.findByReservationGuestIdOrderById(5L)).thenReturn(List.of(c));

    service.delete(1, 5);

    verify(repo).deleteAll(List.of(c));
    verify(prices).recalculate(1);
  }

  @Test
  void deleteWithoutCoverageIsNotFound() {
    when(repo.findByReservationGuestIdOrderById(5L)).thenReturn(List.of());

    assertThat(thrown(() -> service.delete(1, 5)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
  }
}
