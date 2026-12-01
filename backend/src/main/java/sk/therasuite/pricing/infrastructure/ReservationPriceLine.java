package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import sk.therasuite.shared.BaseEntity;

/** Riadok kalkulácie; {@code priceListId} nesie garanciu ceny, {@code payerId == null} platí klient. */
@Entity
@Table(name = "reservation_price_line")
public class ReservationPriceLine extends BaseEntity {

  private Long reservationPriceId;
  private String kind;
  private Long stayId;
  private Long reservationGuestId;
  private LocalDate dateFrom;
  private LocalDate dateTo;
  private int nights;
  private BigDecimal unitAmount;
  private BigDecimal amount;
  private Long payerId;
  private Long priceListId;
  private boolean provisional;
  private Long packageId;
  private BigDecimal vatRate;
  private String source;
  private String note;

  protected ReservationPriceLine() {}

  @SuppressWarnings("java:S107")
  public ReservationPriceLine(
      Long reservationPriceId,
      String kind,
      Long stayId,
      Long reservationGuestId,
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
      String source) {
    this.reservationPriceId = reservationPriceId;
    this.kind = kind;
    this.stayId = stayId;
    this.reservationGuestId = reservationGuestId;
    this.dateFrom = dateFrom;
    this.dateTo = dateTo;
    this.nights = nights;
    this.unitAmount = unitAmount;
    this.amount = amount;
    this.payerId = payerId;
    this.priceListId = priceListId;
    this.provisional = provisional;
    this.packageId = packageId;
    this.vatRate = vatRate;
    this.source = source;
  }

  /** Ručný riadok (zľava so zápornou sumou, príplatok s kladnou) s povinným dôvodom. */
  public static ReservationPriceLine manual(
      Long reservationPriceId,
      LocalDate dateFrom,
      LocalDate dateTo,
      BigDecimal amount,
      String source,
      String note) {
    ReservationPriceLine line =
        new ReservationPriceLine(
            reservationPriceId,
            "MANUAL",
            null,
            null,
            dateFrom,
            dateTo,
            0,
            amount,
            amount,
            null,
            null,
            false,
            null,
            null,
            source);
    line.note = note;
    return line;
  }

  public Long getReservationPriceId() {
    return reservationPriceId;
  }

  public String getKind() {
    return kind;
  }

  public Long getStayId() {
    return stayId;
  }

  public Long getReservationGuestId() {
    return reservationGuestId;
  }

  public LocalDate getDateFrom() {
    return dateFrom;
  }

  public LocalDate getDateTo() {
    return dateTo;
  }

  public int getNights() {
    return nights;
  }

  public BigDecimal getUnitAmount() {
    return unitAmount;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public Long getPayerId() {
    return payerId;
  }

  public Long getPriceListId() {
    return priceListId;
  }

  public boolean isProvisional() {
    return provisional;
  }

  public Long getPackageId() {
    return packageId;
  }

  public BigDecimal getVatRate() {
    return vatRate;
  }

  public String getSource() {
    return source;
  }

  public String getNote() {
    return note;
  }
}
