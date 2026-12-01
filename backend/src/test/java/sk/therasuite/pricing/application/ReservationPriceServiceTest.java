package sk.therasuite.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import sk.therasuite.pricing.domain.PriceData;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.CardRow;

class ReservationPriceServiceTest {

  private static final LocalDate D1 = LocalDate.of(2031, 3, 1);

  private static CardRow card(int nights) {
    return new CardRow(
        1, "RESERVED", D1, D1.plusDays(nights), 1, 1, null, false, false, false, D1);
  }

  private static PriceData.PriceList list(long id, LocalDate from) {
    return new PriceData.PriceList(
        id, from, null, List.of(), List.of(), List.of(), List.of(), List.of());
  }

  @Test
  void pinnedNightsKeepTheirListAndNewNightsGetTheActiveOne() {
    PriceData.PriceList old = list(1, D1.minusDays(30));
    PriceData.PriceList current = list(2, D1.minusDays(1));
    Map<LocalDate, Long> pinned = Map.of(D1, 1L, D1.plusDays(1), 1L);

    List<PriceData.PriceList> effective =
        ReservationPriceService.effectiveLists(card(4), List.of(old, current), pinned);

    assertThat(effective).hasSize(2);
    assertThat(effective.get(0).id()).isEqualTo(1);
    assertThat(effective.get(0).validFrom()).isEqualTo(D1);
    assertThat(effective.get(0).validTo()).isEqualTo(D1.plusDays(2));
    assertThat(effective.get(1).id()).isEqualTo(2);
    assertThat(effective.get(1).validFrom()).isEqualTo(D1.plusDays(2));
    assertThat(effective.get(1).validTo()).isEqualTo(D1.plusDays(4));
  }

  @Test
  void nightsWithoutAnyListAreLeftUncovered() {
    List<PriceData.PriceList> effective =
        ReservationPriceService.effectiveLists(card(2), List.of(), Map.of());

    assertThat(effective).isEmpty();
  }

  @Test
  void dayBreakdownSumsToLineAmount() {
    var line =
        new sk.therasuite.pricing.infrastructure.ReservationPriceLine(
            1L, "ACCOMMODATION", null, 5L, D1, D1.plusDays(3), 3, new BigDecimal("33.33"),
            new BigDecimal("100.00"), null, 1L, false, null, new BigDecimal("19.00"), "rate:1");

    var days = PriceDays.of(9, line, 4, java.time.Instant.EPOCH);

    assertThat(days).hasSize(3);
    assertThat(days.stream().map(d -> d.getGross()).reduce(BigDecimal.ZERO, BigDecimal::add))
        .isEqualByComparingTo("100.00");
    assertThat(days).allSatisfy(d -> assertThat(d.getPayerId()).isEqualTo(4));
  }
}
