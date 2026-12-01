package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import sk.therasuite.shared.BaseEntity;

/** Balík karty na obdobie; {@code reservationGuestId == null} platí pre celú kartu. */
@Entity
@Table(name = "reservation_package")
public class ReservationPackage extends BaseEntity {

  private Long reservationId;
  private Long reservationGuestId;
  private Long packageId;
  private LocalDate dateFrom;
  private LocalDate dateTo;
  private String source;

  protected ReservationPackage() {}

  public ReservationPackage(
      Long reservationId,
      Long reservationGuestId,
      Long packageId,
      LocalDate dateFrom,
      LocalDate dateTo,
      String source) {
    this.reservationId = reservationId;
    this.reservationGuestId = reservationGuestId;
    this.packageId = packageId;
    this.dateFrom = dateFrom;
    this.dateTo = dateTo;
    this.source = source;
  }

  public Long getReservationId() {
    return reservationId;
  }

  public Long getReservationGuestId() {
    return reservationGuestId;
  }

  public Long getPackageId() {
    return packageId;
  }

  public LocalDate getDateFrom() {
    return dateFrom;
  }

  public LocalDate getDateTo() {
    return dateTo;
  }

  public String getSource() {
    return source;
  }

  /** Recepcia potvrdila balík navrhnutý systémom. */
  public void confirm() {
    this.source = "MANUAL";
  }
}
