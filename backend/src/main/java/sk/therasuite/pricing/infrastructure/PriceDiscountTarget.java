package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import sk.therasuite.shared.BaseEntity;

/** Cieľ zľavy; {@code packageId == null} = bežné ubytovanie bez balíka. */
@Entity
@Table(name = "price_discount_target")
public class PriceDiscountTarget extends BaseEntity {

  private Long priceDiscountId;
  private Long packageId;

  protected PriceDiscountTarget() {}

  public PriceDiscountTarget(Long priceDiscountId, Long packageId) {
    apply(priceDiscountId, packageId);
  }

  public void apply(Long priceDiscountId, Long packageId) {
    this.priceDiscountId = priceDiscountId;
    this.packageId = packageId;
  }

  public Long getPriceDiscountId() {
    return priceDiscountId;
  }

  public Long getPackageId() {
    return packageId;
  }
}
