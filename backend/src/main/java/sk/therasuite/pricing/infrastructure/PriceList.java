package sk.therasuite.pricing.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "price_list")
public class PriceList extends BaseEntity {

  public static final String DRAFT = "DRAFT";
  public static final String ACTIVE = "ACTIVE";
  public static final String ARCHIVED = "ARCHIVED";

  private String name;
  private LocalDate validFrom;
  private LocalDate validTo;
  private String status;

  protected PriceList() {}

  /** Nový cenník vždy vzniká ako koncept. */
  public PriceList(String name, LocalDate validFrom, LocalDate validTo) {
    this.name = name;
    this.validFrom = validFrom;
    this.validTo = validTo;
    this.status = DRAFT;
  }

  public String getName() {
    return name;
  }

  public LocalDate getValidFrom() {
    return validFrom;
  }

  public LocalDate getValidTo() {
    return validTo;
  }

  public String getStatus() {
    return status;
  }

  public boolean isDraft() {
    return DRAFT.equals(status);
  }

  public void update(String name, LocalDate validFrom, LocalDate validTo) {
    this.name = name;
    this.validFrom = validFrom;
    this.validTo = validTo;
  }

  public void activate() {
    this.status = ACTIVE;
  }

  public void archive() {
    this.status = ARCHIVED;
  }
}
