package sk.therasuite.pricing.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import sk.therasuite.pricing.domain.PriceResult;
import sk.therasuite.pricing.domain.PricingException;
import sk.therasuite.pricing.infrastructure.ReservationPrice;
import sk.therasuite.pricing.infrastructure.ReservationPriceLine;
import sk.therasuite.shared.application.ApiException;

/**
 * Kalkulácia pre odpoveď API: súčty za klienta a platiteľa a riadky. Pri výpočte bez uloženia
 * (náhľad, ponuka) sú {@code calculatedAt} a ID riadkov {@code null}.
 */
public record PriceView(
    Long reservationId,
    boolean stale,
    boolean locked,
    Instant calculatedAt,
    BigDecimal total,
    BigDecimal totalClient,
    BigDecimal totalPayer,
    List<LineView> lines,
    List<WarningView> warnings) {

  public record LineView(
      Long id,
      String kind,
      Long stayId,
      Long guestId,
      LocalDate dateFrom,
      LocalDate dateTo,
      int nights,
      BigDecimal unitAmount,
      BigDecimal amount,
      Long payerId,
      Long priceListId,
      boolean provisional,
      Long packageId,
      BigDecimal vatRate,
      String source,
      String note) {}

  public record WarningView(String code, Long guestId, LocalDate date) {}

  /** Rozdiel nového výpočtu oproti uloženej cene (náhľad „čo ak“, preceňovanie). */
  public record Comparison(PriceView price, BigDecimal previousTotal, BigDecimal difference) {}

  static PriceView of(ReservationPrice price, List<ReservationPriceLine> lines) {
    return new PriceView(
        price.getReservationId(),
        price.isStale(),
        price.isLocked(),
        price.getCalculatedAt(),
        price.getTotal(),
        price.getTotalClient(),
        price.getTotalPayer(),
        lines.stream().map(PriceView::line).toList(),
        List.of());
  }

  /** Výsledok výpočtu spolu s ručnými riadkami karty (ak nejaké sú). */
  static PriceView of(
      Long reservationId,
      PriceResult result,
      List<ReservationPriceLine> manualLines,
      boolean locked) {
    BigDecimal manual =
        manualLines.stream().map(ReservationPriceLine::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    List<LineView> lines =
        new java.util.ArrayList<>(result.lines().stream().map(PriceView::line).toList());
    manualLines.forEach(l -> lines.add(line(l)));
    return new PriceView(
        reservationId,
        false,
        locked,
        null,
        result.total().add(manual),
        result.totalClient().add(manual),
        result.totalPayer(),
        lines,
        result.warnings().stream()
            .map(w -> new WarningView(w.code(), w.guestId(), w.date()))
            .toList());
  }

  private static LineView line(ReservationPriceLine l) {
    return new LineView(
        l.getId(),
        l.getKind(),
        l.getStayId(),
        l.getReservationGuestId(),
        l.getDateFrom(),
        l.getDateTo(),
        l.getNights(),
        l.getUnitAmount(),
        l.getAmount(),
        l.getPayerId(),
        l.getPriceListId(),
        l.isProvisional(),
        l.getPackageId(),
        l.getVatRate(),
        l.getSource(),
        l.getNote());
  }

  private static LineView line(PriceResult.Line l) {
    return new LineView(
        null,
        l.kind().name(),
        l.stayId(),
        l.guestId(),
        l.dateFrom(),
        l.dateTo(),
        l.nights(),
        l.unitAmount(),
        l.amount(),
        l.payerId(),
        l.priceListId(),
        l.provisional(),
        l.packageId(),
        l.allocations().isEmpty() ? null : l.allocations().get(0).vatRate(),
        l.source(),
        null);
  }

  /** Chyba výpočtu ceny ako jednotná chyba API (kód {@code NO_RATE}, {@code NO_PRICE_LIST}…). */
  static ApiException error(PricingException e) {
    return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, e.code().name(), e.getMessage());
  }
}
