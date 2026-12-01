package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.application.ManualPriceLineService.ManualLineCommand;
import sk.therasuite.pricing.application.ManualPriceLineService.Type;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.CardRow;
import sk.therasuite.pricing.infrastructure.ReservationPrice;
import sk.therasuite.pricing.infrastructure.ReservationPriceLine;
import sk.therasuite.pricing.infrastructure.ReservationPriceLineRepository;
import sk.therasuite.pricing.infrastructure.ReservationPriceRepository;
import sk.therasuite.shared.application.ApiException;

class ManualPriceLineServiceTest {

  private static final LocalDate D1 = LocalDate.of(2031, 3, 1);

  private final ReservationPriceRepository prices = mock(ReservationPriceRepository.class);
  private final ReservationPriceLineRepository lines = mock(ReservationPriceLineRepository.class);
  private final PriceInputQueries inputs = mock(PriceInputQueries.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private final List<ReservationPriceLine> stored = new ArrayList<>();
  private ReservationPrice price;
  private ManualPriceLineService service;

  @BeforeEach
  void setUp() {
    service = new ManualPriceLineService(prices, lines, inputs, permissions);
    when(inputs.card(1))
        .thenReturn(
            new CardRow(1, "RESERVED", D1, D1.plusDays(2), 1, 1, null, false, false, false, D1));
    price = new ReservationPrice(1L);
    price.setTotals(new BigDecimal("200.00"), new BigDecimal("200.00"), BigDecimal.ZERO);
    when(prices.findByReservationId(1L)).thenReturn(Optional.of(price));
    when(lines.findByReservationPriceIdOrderById(any())).thenAnswer(i -> List.copyOf(stored));
    when(lines.saveAndFlush(any()))
        .thenAnswer(
            i -> {
              stored.add(i.getArgument(0));
              return i.getArgument(0);
            });
    when(permissions.limit(Permissions.PRICE_OVERRIDE)).thenReturn(10);
  }

  private static ManualLineCommand discount(String percent, String amount, String note) {
    return new ManualLineCommand(
        Type.DISCOUNT,
        percent == null ? null : new BigDecimal(percent),
        amount == null ? null : new BigDecimal(amount),
        note);
  }

  private static ApiException api(Runnable r) {
    return (ApiException) assertThatThrownBy(r::run).isInstanceOf(ApiException.class).actual();
  }

  @Test
  void percentDiscountWithinLimitReducesClientTotal() {
    PriceView view = service.add(1, discount("5", null, "Reklamácia izby"));

    assertThat(view.totalClient()).isEqualByComparingTo("190.00");
    assertThat(view.total()).isEqualByComparingTo("190.00");
    assertThat(view.lines()).singleElement()
        .satisfies(
            l -> {
              assertThat(l.kind()).isEqualTo("MANUAL");
              assertThat(l.amount()).isEqualByComparingTo("-10.00");
              assertThat(l.note()).isEqualTo("Reklamácia izby");
            });
  }

  @Test
  void amountDiscountIsComparedToLimitAsPercent() {
    assertThat(api(() -> service.add(1, discount(null, "20.01", "Dôvod"))).getCode())
        .isEqualTo("DISCOUNT_LIMIT_EXCEEDED");
    assertThat(service.add(1, discount(null, "20.00", "Dôvod")).totalClient())
        .isEqualByComparingTo("180.00");
  }

  @Test
  void discountOverLimitIsForbiddenAlsoCumulatively() {
    service.add(1, discount("6", null, "Prvá"));

    ApiException e = api(() -> service.add(1, discount("5", null, "Druhá")));

    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(e.getCode()).isEqualTo("DISCOUNT_LIMIT_EXCEEDED");
  }

  @Test
  void higherLimitAllowsLargerDiscount() {
    when(permissions.limit(Permissions.PRICE_OVERRIDE)).thenReturn(100);

    assertThat(service.add(1, discount("50", null, "Dôvod")).totalClient())
        .isEqualByComparingTo("100.00");
  }

  @Test
  void reasonIsRequired() {
    assertThat(api(() -> service.add(1, discount("5", null, " "))).getCode())
        .isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void discountNeedsExactlyOneOfPercentAndAmount() {
    assertThat(api(() -> service.add(1, discount(null, null, "x"))).getCode())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(api(() -> service.add(1, discount("5", "5", "x"))).getCode())
        .isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void surchargeIncreasesTotalWithoutLimit() {
    var cmd = new ManualLineCommand(Type.SURCHARGE, null, new BigDecimal("25"), "Extra služba");

    PriceView view = service.add(1, cmd);

    assertThat(view.totalClient()).isEqualByComparingTo("225.00");
    assertThat(api(() -> service.add(1, new ManualLineCommand(Type.SURCHARGE, null, new BigDecimal("-1"), "x"))).getCode())
        .isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void missingPermissionIsPropagated() {
    when(permissions.limit(Permissions.PRICE_OVERRIDE)).thenThrow(new AccessDeniedException("x"));

    assertThatThrownBy(() -> service.add(1, discount("5", null, "x")))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void lockedPriceRejectsChanges() {
    price.lock(Instant.now(), null);

    assertThat(api(() -> service.add(1, discount("5", null, "x"))).getCode())
        .isEqualTo("PRICE_LOCKED");
    assertThat(api(() -> service.delete(1, 3)).getCode()).isEqualTo("PRICE_LOCKED");
  }

  @Test
  void deleteRemovesOnlyManualLineOfThisCard() {
    service.add(1, discount("5", null, "Dôvod"));
    ReservationPriceLine line = stored.get(0);
    when(lines.findById(8L)).thenReturn(Optional.of(line));
    when(lines.findById(9L)).thenReturn(Optional.empty());

    PriceView view = service.delete(1, 8);

    verify(lines).delete(line);
    assertThat(view.totalClient()).isEqualByComparingTo("200.00");
    assertThat(api(() -> service.delete(1, 9)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void cardWithoutCalculationIsNotFound() {
    when(prices.findByReservationId(1L)).thenReturn(Optional.empty());

    assertThat(api(() -> service.add(1, discount("5", null, "x"))).getStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }
}
