package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "package")
public class PricePackage extends BaseEntity {

  private String code;
  private String name;
  private String boardType;
  private int proceduresPerDay;
  private Integer minNights;
  private Integer maxNights;
  private String kind;
  private String addonType;
  private boolean active;

  protected PricePackage() {}

  public PricePackage(
      String code,
      String name,
      String boardType,
      int proceduresPerDay,
      Integer minNights,
      Integer maxNights,
      String kind,
      String addonType,
      boolean active) {
    apply(code, name, boardType, proceduresPerDay, minNights, maxNights, kind, addonType, active);
  }

  public void apply(
      String code,
      String name,
      String boardType,
      int proceduresPerDay,
      Integer minNights,
      Integer maxNights,
      String kind,
      String addonType,
      boolean active) {
    this.code = code;
    this.name = name;
    this.boardType = boardType;
    this.proceduresPerDay = proceduresPerDay;
    this.minNights = minNights;
    this.maxNights = maxNights;
    this.kind = kind;
    this.addonType = addonType;
    this.active = active;
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public String getBoardType() {
    return boardType;
  }

  public int getProceduresPerDay() {
    return proceduresPerDay;
  }

  public Integer getMinNights() {
    return minNights;
  }

  public Integer getMaxNights() {
    return maxNights;
  }

  public String getKind() {
    return kind;
  }

  public String getAddonType() {
    return addonType;
  }

  public boolean isActive() {
    return active;
  }
}
