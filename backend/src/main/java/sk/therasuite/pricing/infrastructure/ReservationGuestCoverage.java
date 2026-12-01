package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import sk.therasuite.shared.BaseEntity;

/**
 * Potvrdenie poisťovne hosťa: noci v {@code [dateFrom, dateTo)} hradí platiteľ (hradený balík).
 * Ide o osobné údaje hosťa, ich čítanie sa audituje.
 */
@Entity
@Table(name = "reservation_guest_coverage")
public class ReservationGuestCoverage extends BaseEntity {

  private Long reservationGuestId;
  private Long payerId;
  private String approvalNo;
  private LocalDate dateFrom;
  private LocalDate dateTo;

  protected ReservationGuestCoverage() {}

  public ReservationGuestCoverage(
      Long reservationGuestId,
      Long payerId,
      String approvalNo,
      LocalDate dateFrom,
      LocalDate dateTo) {
    this.reservationGuestId = reservationGuestId;
    update(payerId, approvalNo, dateFrom, dateTo);
  }

  public final void update(Long payerId, String approvalNo, LocalDate dateFrom, LocalDate dateTo) {
    this.payerId = payerId;
    this.approvalNo = approvalNo;
    this.dateFrom = dateFrom;
    this.dateTo = dateTo;
  }

  public Long getReservationGuestId() {
    return reservationGuestId;
  }

  public Long getPayerId() {
    return payerId;
  }

  public String getApprovalNo() {
    return approvalNo;
  }

  public LocalDate getDateFrom() {
    return dateFrom;
  }

  public LocalDate getDateTo() {
    return dateTo;
  }
}
