package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "price_rate")
public class PriceRate extends BaseEntity {

  private Long priceSeasonId;
  private Long roomCategoryId;
  private Long packageId;
  private Integer occupancy;
  private BigDecimal amount;
  private BigDecimal extraBedAmount;
  private String unit;
  private Integer nights;
  private BigDecimal vatRate;

  protected PriceRate() {}

  public PriceRate(
      Long priceSeasonId,
      Long roomCategoryId,
      Long packageId,
      Integer occupancy,
      BigDecimal amount,
      BigDecimal extraBedAmount,
      String unit,
      Integer nights,
      BigDecimal vatRate) {
    apply(
        priceSeasonId,
        roomCategoryId,
        packageId,
        occupancy,
        amount,
        extraBedAmount,
        unit,
        nights,
        vatRate);
  }

  public void apply(
      Long priceSeasonId,
      Long roomCategoryId,
      Long packageId,
      Integer occupancy,
      BigDecimal amount,
      BigDecimal extraBedAmount,
      String unit,
      Integer nights,
      BigDecimal vatRate) {
    this.priceSeasonId = priceSeasonId;
    this.roomCategoryId = roomCategoryId;
    this.packageId = packageId;
    this.occupancy = occupancy;
    this.amount = amount;
    this.extraBedAmount = extraBedAmount;
    this.unit = unit;
    this.nights = nights;
    this.vatRate = vatRate;
  }

  public Long getPriceSeasonId() {
    return priceSeasonId;
  }

  public Long getRoomCategoryId() {
    return roomCategoryId;
  }

  public Long getPackageId() {
    return packageId;
  }

  public Integer getOccupancy() {
    return occupancy;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public BigDecimal getExtraBedAmount() {
    return extraBedAmount;
  }

  public String getUnit() {
    return unit;
  }

  public Integer getNights() {
    return nights;
  }

  public BigDecimal getVatRate() {
    return vatRate;
  }
}
