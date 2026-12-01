package sk.therasuite.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Výsledok výpočtu: riadky kalkulácie a súčty. {@code total = totalClient + totalPayer}; riadky s
 * {@code payerId == null} platí klient.
 */
public record PriceResult(
    List<Line> lines,
    List<Warning> warnings,
    BigDecimal total,
    BigDecimal totalClient,
    BigDecimal totalPayer) {

  public enum LineKind {
    ACCOMMODATION,
    PACKAGE,
    ADDON,
    SURCHARGE,
    DISCOUNT,
    COVERAGE
  }

  /**
   * @param fixedStayPrice riadok je cena za pobyt ({@code PER_STAY}), nie cena za noc
   * @param allocations rozpis sumy riadka na ubytovanie, stravu a služby s DPH; súčet = {@code
   *     amount}
   */
  public record Line(
      LineKind kind,
      Long guestId,
      Long stayId,
      LocalDate dateFrom,
      LocalDate dateTo,
      int nights,
      BigDecimal unitAmount,
      BigDecimal amount,
      Long payerId,
      long priceListId,
      Long packageId,
      boolean provisional,
      boolean fixedStayPrice,
      String source,
      List<Allocation> allocations) {}

  public record Allocation(
      PriceData.ServicePart part,
      String serviceCode,
      BigDecimal gross,
      BigDecimal vatRate,
      BigDecimal net,
      BigDecimal vat) {}

  /**
   * Upozornenie: {@code MISSING_AGE} (hosť bez dátumu narodenia sa oceňuje ako dospelý) alebo
   * {@code COVERAGE_ENDED} (od {@code date} platí noci hosťa klient, lebo sú mimo schváleného
   * obdobia poisťovne).
   */
  public record Warning(String code, Long guestId, LocalDate date) {
    public Warning(String code, Long guestId) {
      this(code, guestId, null);
    }
  }
}
