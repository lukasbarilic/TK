package sk.therasuite.catalog.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import sk.therasuite.shared.BaseEntity;

@Entity
@Table(name = "base_category")
public class BaseCategory extends BaseEntity {

  private String name;
  private boolean active;

  public String getName() {
    return name;
  }

  public boolean isActive() {
    return active;
  }
}
