package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import sk.therasuite.shared.BaseEntity;

/** Rozpis tržby a DPH za deň; {@code postedAt} sa nastaví pri uzavretí karty. */
@Entity
@Table(name = "reservation_price_day")
public class ReservationPriceDay extends BaseEntity {

  private Long reservationPriceId;

  @Column(name = "date")
  private LocalDate day;

  private String part;
  private String serviceCode;
  private Long reservationGuestId;
  private Long payerId;
  private BigDecimal gross;
  private BigDecimal vatRate;
  private BigDecimal net;
  private BigDecimal vat;
  private Instant postedAt;

  protected ReservationPriceDay() {}

  @SuppressWarnings("java:S107")
  public ReservationPriceDay(
      Long reservationPriceId,
      LocalDate day,
      String part,
      String serviceCode,
      Long reservationGuestId,
      Long payerId,
      BigDecimal gross,
      BigDecimal vatRate,
      BigDecimal net,
      BigDecimal vat,
      Instant postedAt) {
    this.reservationPriceId = reservationPriceId;
    this.day = day;
    this.part = part;
    this.serviceCode = serviceCode;
    this.reservationGuestId = reservationGuestId;
    this.payerId = payerId;
    this.gross = gross;
    this.vatRate = vatRate;
    this.net = net;
    this.vat = vat;
    this.postedAt = postedAt;
  }

  public Long getReservationPriceId() {
    return reservationPriceId;
  }

  public LocalDate getDay() {
    return day;
  }

  public String getPart() {
    return part;
  }

  public String getServiceCode() {
    return serviceCode;
  }

  public Long getPayerId() {
    return payerId;
  }

  public BigDecimal getGross() {
    return gross;
  }

  public Instant getPostedAt() {
    return postedAt;
  }
}
