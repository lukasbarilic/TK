package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "price_discount")
public class PriceDiscount extends BaseEntity {

  private Long priceListId;
  private String code;
  private String type;
  private BigDecimal percent;
  private BigDecimal amount;
  private Integer minNights;
  private Integer minDaysBefore;
  private String ageGroupCode;
  private String promoCode;
  private boolean appliesToFixedStay;
  private int priority;
  private LocalDate validFrom;
  private LocalDate validTo;

  protected PriceDiscount() {}

  public PriceDiscount(
      Long priceListId,
      String code,
      String type,
      BigDecimal percent,
      BigDecimal amount,
      Integer minNights,
      Integer minDaysBefore,
      String ageGroupCode,
      String promoCode,
      boolean appliesToFixedStay,
      int priority,
      LocalDate validFrom,
      LocalDate validTo) {
    apply(
        priceListId,
        code,
        type,
        percent,
        amount,
        minNights,
        minDaysBefore,
        ageGroupCode,
        promoCode,
        appliesToFixedStay,
        priority,
        validFrom,
        validTo);
  }

  public void apply(
      Long priceListId,
      String code,
      String type,
      BigDecimal percent,
      BigDecimal amount,
      Integer minNights,
      Integer minDaysBefore,
      String ageGroupCode,
      String promoCode,
      boolean appliesToFixedStay,
      int priority,
      LocalDate validFrom,
      LocalDate validTo) {
    this.priceListId = priceListId;
    this.code = code;
    this.type = type;
    this.percent = percent;
    this.amount = amount;
    this.minNights = minNights;
    this.minDaysBefore = minDaysBefore;
    this.ageGroupCode = ageGroupCode;
    this.promoCode = promoCode;
    this.appliesToFixedStay = appliesToFixedStay;
    this.priority = priority;
    this.validFrom = validFrom;
    this.validTo = validTo;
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

  public BigDecimal getPercent() {
    return percent;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public Integer getMinNights() {
    return minNights;
  }

  public Integer getMinDaysBefore() {
    return minDaysBefore;
  }

  public String getAgeGroupCode() {
    return ageGroupCode;
  }

  public String getPromoCode() {
    return promoCode;
  }

  public boolean isAppliesToFixedStay() {
    return appliesToFixedStay;
  }

  public int getPriority() {
    return priority;
  }

  public LocalDate getValidFrom() {
    return validFrom;
  }

  public LocalDate getValidTo() {
    return validTo;
  }
}
