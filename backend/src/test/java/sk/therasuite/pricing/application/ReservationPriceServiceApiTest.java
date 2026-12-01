package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import sk.therasuite.businessday.application.BusinessDateProvider;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.CardRow;
import sk.therasuite.pricing.infrastructure.ReservationPrice;
import sk.therasuite.pricing.infrastructure.ReservationPriceDayRepository;
import sk.therasuite.pricing.infrastructure.ReservationPriceLineRepository;
import sk.therasuite.pricing.infrastructure.ReservationPriceRepository;
import sk.therasuite.shared.application.ApiException;

/** REST operácie nad cenou karty: oprávnenia, zámok, chýbajúca kalkulácia. */
class ReservationPriceServiceApiTest {

  private static final LocalDate D1 = LocalDate.of(2031, 3, 1);

  private final PriceInputQueries inputs = mock(PriceInputQueries.class);
  private final ReservationPriceRepository prices = mock(ReservationPriceRepository.class);
  private final ReservationPriceLineRepository lines = mock(ReservationPriceLineRepository.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private ReservationPriceService service;
  private ReservationPrice price;

  @BeforeEach
  void setUp() {
    service =
        new ReservationPriceService(
            inputs,
            prices,
            lines,
            mock(ReservationPriceDayRepository.class),
            mock(BusinessDateProvider.class),
            permissions,
            mock(EntityManager.class));
    when(inputs.card(1))
        .thenReturn(
            new CardRow(1, "RESERVED", D1, D1.plusDays(2), 1, 1, null, false, false, false, D1));
    price = new ReservationPrice(1L);
    when(prices.findByReservationId(1L)).thenReturn(Optional.of(price));
    when(prices.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    when(lines.findByReservationPriceIdOrderById(any())).thenReturn(List.of());
  }

  private static ApiException api(Runnable r) {
    return (ApiException) assertThatThrownBy(r::run).isInstanceOf(ApiException.class).actual();
  }

  @Test
  void viewReturnsStoredCalculation() {
    PriceView view = service.view(1);

    assertThat(view.reservationId()).isEqualTo(1);
    assertThat(view.locked()).isFalse();
    verify(permissions).require(Permissions.PRICE_VIEW);
  }

  @Test
  void viewOfUnknownCardOrMissingCalculationIsNotFound() {
    assertThat(api(() -> service.view(2)).getCode()).isEqualTo("NOT_FOUND");
    when(prices.findByReservationId(1L)).thenReturn(Optional.empty());
    assertThat(api(() -> service.view(1)).getCode()).isEqualTo("NOT_FOUND");
  }

  @Test
  void permissionsGuardEveryOperation() {
    doThrow(new AccessDeniedException("x")).when(permissions).require(Permissions.PRICE_VIEW);
    doThrow(new AccessDeniedException("x")).when(permissions).require(Permissions.PRICE_EDIT);
    doThrow(new AccessDeniedException("x")).when(permissions).require(Permissions.PRICE_OVERRIDE);

    assertThatThrownBy(() -> service.view(1)).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.preview(1, ReservationPriceService.WhatIf.NONE))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.recalculateOnRequest(1))
        .isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.reprice(1)).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.lock(1)).isInstanceOf(AccessDeniedException.class);
    assertThatThrownBy(() -> service.unlock(1)).isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void lockAndUnlockToggleTheLock() {
    assertThat(service.lock(1).locked()).isTrue();
    assertThat(price.isLocked()).isTrue();
    assertThat(service.lock(1).locked()).isTrue();

    assertThat(service.unlock(1).locked()).isFalse();
    assertThat(price.isLocked()).isFalse();
    verify(prices, org.mockito.Mockito.times(2)).saveAndFlush(price);
  }

  @Test
  void lockedPriceCannotBeRecalculatedOrRepriced() {
    price.lock(Instant.now(), null);

    assertThat(api(() -> service.recalculateOnRequest(1)).getCode()).isEqualTo("PRICE_LOCKED");
    assertThat(api(() -> service.reprice(1)).getCode()).isEqualTo("PRICE_LOCKED");
    assertThat(api(() -> service.requireUnlocked(1)).getCode()).isEqualTo("PRICE_LOCKED");
  }

  @Test
  void repriceNeedsExistingCalculation() {
    when(prices.findByReservationId(1L)).thenReturn(Optional.empty());

    assertThat(api(() -> service.reprice(1)).getCode()).isEqualTo("NOT_FOUND");
    verify(prices, never()).saveAndFlush(any());
  }

  @Test
  void lockOfUnknownCardIsNotFound() {
    assertThat(api(() -> service.lock(2)).getCode()).isEqualTo("NOT_FOUND");
  }
}
