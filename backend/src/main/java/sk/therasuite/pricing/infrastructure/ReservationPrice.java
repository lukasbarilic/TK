package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import sk.therasuite.shared.BaseEntity;

/** Uložená kalkulácia karty: súčty, zámok a príznak neaktuálnosti. */
@Entity
@Table(name = "reservation_price")
public class ReservationPrice extends BaseEntity {

  private Long reservationId;
  private Instant calculatedAt;
  private BigDecimal total = BigDecimal.ZERO;
  private BigDecimal totalClient = BigDecimal.ZERO;
  private BigDecimal totalPayer = BigDecimal.ZERO;
  private Instant lockedAt;
  private Long lockedBy;
  private boolean stale;

  protected ReservationPrice() {}

  public ReservationPrice(Long reservationId) {
    this.reservationId = reservationId;
    this.calculatedAt = Instant.now();
  }

  public Long getReservationId() {
    return reservationId;
  }

  public Instant getCalculatedAt() {
    return calculatedAt;
  }

  public BigDecimal getTotal() {
    return total;
  }

  public BigDecimal getTotalClient() {
    return totalClient;
  }

  public BigDecimal getTotalPayer() {
    return totalPayer;
  }

  public Instant getLockedAt() {
    return lockedAt;
  }

  public Long getLockedBy() {
    return lockedBy;
  }

  public boolean isLocked() {
    return lockedAt != null;
  }

  public boolean isStale() {
    return stale;
  }

  /** Súčty sa menia len ak sa naozaj zmenili, aby audit nezapisoval prázdne zmeny. */
  public void setTotals(BigDecimal total, BigDecimal totalClient, BigDecimal totalPayer) {
    if (this.total.compareTo(total) != 0
        || this.totalClient.compareTo(totalClient) != 0
        || this.totalPayer.compareTo(totalPayer) != 0) {
      this.total = total;
      this.totalClient = totalClient;
      this.totalPayer = totalPayer;
      this.calculatedAt = Instant.now();
    }
  }

  public void setStale(boolean stale) {
    this.stale = stale;
  }

  public void unlock() {
    this.lockedAt = null;
    this.lockedBy = null;
  }

  public void lock(Instant at, Long userId) {
    this.lockedAt = at;
    this.lockedBy = userId;
  }
}
