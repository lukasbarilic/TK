package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "price_surcharge")
public class PriceSurcharge extends BaseEntity {

  private Long priceListId;
  private String code;
  private String type;
  private BigDecimal amount;
  private String amountKind;
  private BigDecimal vatRate;

  protected PriceSurcharge() {}

  public PriceSurcharge(
      Long priceListId,
      String code,
      String type,
      BigDecimal amount,
      String amountKind,
      BigDecimal vatRate) {
    apply(priceListId, code, type, amount, amountKind, vatRate);
  }

  public void apply(
      Long priceListId,
      String code,
      String type,
      BigDecimal amount,
      String amountKind,
      BigDecimal vatRate) {
    this.priceListId = priceListId;
    this.code = code;
    this.type = type;
    this.amount = amount;
    this.amountKind = amountKind;
    this.vatRate = vatRate;
  }

  public Long getPriceListId() {
    return priceListId;
  }

  public String getCode() {
    return code;
  }

  public String getType() {
    return type;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public String getAmountKind() {
    return amountKind;
  }

  public BigDecimal getVatRate() {
    return vatRate;
  }
}
