package sk.therasuite.pricing.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import sk.therasuite.pricing.infrastructure.ReservationPriceDay;
import sk.therasuite.pricing.infrastructure.ReservationPriceLine;

/**
 * Rozpis sumy riadka po dňoch pre tržbu a DPH: suma sa rozdelí rovnomerne na noci riadka, zvyšok
 * po zaokrúhlení ide na poslednú noc, takže súčet dní sedí na cent. Riadok bez nocí (príplatok,
 * zľava) sa účtuje v prvý deň.
 */
final class PriceDays {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  private PriceDays() {}

  static List<ReservationPriceDay> of(
      long priceId, ReservationPriceLine line, long cardPayerId, Instant postedAt) {
    int count = Math.max(line.getNights(), 1);
    BigDecimal part =
        line.getAmount().divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
    BigDecimal vatRate = line.getVatRate() == null ? BigDecimal.ZERO : line.getVatRate();
    long payer = line.getPayerId() != null ? line.getPayerId() : cardPayerId;
    List<ReservationPriceDay> result = new ArrayList<>();
    BigDecimal rest = line.getAmount();
    for (int i = 0; i < count; i++) {
      BigDecimal gross = i == count - 1 ? rest : part;
      rest = rest.subtract(gross);
      BigDecimal net =
          gross.divide(BigDecimal.ONE.add(vatRate.divide(HUNDRED)), 2, RoundingMode.HALF_UP);
      LocalDate day = line.getDateFrom().plusDays(i);
      result.add(
          new ReservationPriceDay(
              priceId,
              day,
              partOf(line),
              line.getSource(),
              line.getReservationGuestId(),
              payer,
              gross,
              vatRate,
              net,
              gross.subtract(net),
              postedAt));
    }
    return result;
  }

  private static String partOf(ReservationPriceLine line) {
    return switch (line.getKind()) {
      case "SURCHARGE", "DISCOUNT" -> "SERVICES";
      default -> "ACCOMMODATION";
    };
  }
}
