package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "occupancy_modifier")
public class OccupancyModifier extends BaseEntity {

  private Long priceListId;
  private Long roomCategoryId;
  private Integer personOrder;
  private String ageGroupCode;
  private String bedType;
  private String kind;
  private BigDecimal value;
  private int priority;

  protected OccupancyModifier() {}

  public OccupancyModifier(
      Long priceListId,
      Long roomCategoryId,
      Integer personOrder,
      String ageGroupCode,
      String bedType,
      String kind,
      BigDecimal value,
      int priority) {
    apply(priceListId, roomCategoryId, personOrder, ageGroupCode, bedType, kind, value, priority);
  }

  public void apply(
      Long priceListId,
      Long roomCategoryId,
      Integer personOrder,
      String ageGroupCode,
      String bedType,
      String kind,
      BigDecimal value,
      int priority) {
    this.priceListId = priceListId;
    this.roomCategoryId = roomCategoryId;
    this.personOrder = personOrder;
    this.ageGroupCode = ageGroupCode;
    this.bedType = bedType;
    this.kind = kind;
    this.value = value;
    this.priority = priority;
  }

  public Long getPriceListId() {
    return priceListId;
  }

  public Long getRoomCategoryId() {
    return roomCategoryId;
  }

  public Integer getPersonOrder() {
    return personOrder;
  }

  public String getAgeGroupCode() {
    return ageGroupCode;
  }

  public String getBedType() {
    return bedType;
  }

  public String getKind() {
    return kind;
  }

  public BigDecimal getValue() {
    return value;
  }

  public int getPriority() {
    return priority;
  }
}
