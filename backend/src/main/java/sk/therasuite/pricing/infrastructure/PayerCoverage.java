package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import sk.therasuite.shared.BaseEntity;

/** Zmluvná úhrada platiteľa za noc hradeného balíka. */
@Entity
@Table(name = "payer_coverage")
public class PayerCoverage extends BaseEntity {

  private Long payerId;
  private Long packageId;
  private Long roomCategoryId;
  private LocalDate validFrom;
  private LocalDate validTo;
  private BigDecimal amountPerNight;

  protected PayerCoverage() {}

  public PayerCoverage(
      Long payerId,
      Long packageId,
      Long roomCategoryId,
      LocalDate validFrom,
      LocalDate validTo,
      BigDecimal amountPerNight) {
    apply(payerId, packageId, roomCategoryId, validFrom, validTo, amountPerNight);
  }

  public void apply(
      Long payerId,
      Long packageId,
      Long roomCategoryId,
      LocalDate validFrom,
      LocalDate validTo,
      BigDecimal amountPerNight) {
    this.payerId = payerId;
    this.packageId = packageId;
    this.roomCategoryId = roomCategoryId;
    this.validFrom = validFrom;
    this.validTo = validTo;
    this.amountPerNight = amountPerNight;
  }

  public Long getPayerId() {
    return payerId;
  }

  public Long getPackageId() {
    return packageId;
  }

  public Long getRoomCategoryId() {
    return roomCategoryId;
  }

  public LocalDate getValidFrom() {
    return validFrom;
  }

  public LocalDate getValidTo() {
    return validTo;
  }

  public BigDecimal getAmountPerNight() {
    return amountPerNight;
  }
}
