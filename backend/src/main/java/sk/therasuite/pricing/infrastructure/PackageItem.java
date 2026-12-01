package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "package_item")
public class PackageItem extends BaseEntity {

  private Long packageId;
  private String serviceCode;
  private String name;
  private String part;
  private BigDecimal allocatedAmount;
  private BigDecimal vatRate;
  private String unit;
  private String frequency;
  private int quantity;

  protected PackageItem() {}

  public PackageItem(
      Long packageId,
      String serviceCode,
      String name,
      String part,
      BigDecimal allocatedAmount,
      BigDecimal vatRate,
      String unit,
      String frequency,
      int quantity) {
    apply(packageId, serviceCode, name, part, allocatedAmount, vatRate, unit, frequency, quantity);
  }

  public void apply(
      Long packageId,
      String serviceCode,
      String name,
      String part,
      BigDecimal allocatedAmount,
      BigDecimal vatRate,
      String unit,
      String frequency,
      int quantity) {
    this.packageId = packageId;
    this.serviceCode = serviceCode;
    this.name = name;
    this.part = part;
    this.allocatedAmount = allocatedAmount;
    this.vatRate = vatRate;
    this.unit = unit;
    this.frequency = frequency;
    this.quantity = quantity;
  }

  public Long getPackageId() {
    return packageId;
  }

  public String getServiceCode() {
    return serviceCode;
  }

  public String getName() {
    return name;
  }

  public String getPart() {
    return part;
  }

  public BigDecimal getAllocatedAmount() {
    return allocatedAmount;
  }

  public BigDecimal getVatRate() {
    return vatRate;
  }

  public String getUnit() {
    return unit;
  }

  public String getFrequency() {
    return frequency;
  }

  public int getQuantity() {
    return quantity;
  }
}
