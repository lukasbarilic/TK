package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Pomocné čítania pre správu cenníkov (len čítanie; zápisy idú cez entity kvôli auditu). */
@Repository
public class PricingAdminQueries {

  private final JdbcTemplate jdbc;

  public PricingAdminQueries(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public boolean roomCategoryExists(long id) {
    return exists("select count(*) from room_category where id = ?", id);
  }

  /** Typ platiteľa ({@code SELF}, {@code INSURER}, {@code COMPANY}) alebo {@code null}. */
  public String payerType(long id) {
    List<String> types = jdbc.queryForList("select type from payer where id = ?", String.class, id);
    return types.isEmpty() ? null : types.get(0);
  }

  /** Balík má sadzbu v cenníku v stave ACTIVE; jeho služby sa vtedy už nemenia. */
  public boolean packageUsedInActiveList(long packageId) {
    return exists(
        "select count(*) from price_rate r join price_season s on s.id = r.price_season_id"
            + " join price_list l on l.id = s.price_list_id"
            + " where r.package_id = ? and l.status = 'ACTIVE'",
        packageId);
  }

  /** Veková skupina je použitá v pravidle niektorého cenníka. */
  public boolean ageGroupUsed(String code) {
    return exists(
        "select (select count(*) from occupancy_modifier where age_group_code = ?)"
            + " + (select count(*) from price_discount where age_group_code = ?)",
        code,
        code);
  }

  private boolean exists(String sql, Object... args) {
    Long count = jdbc.queryForObject(sql, Long.class, args);
    return count != null && count > 0;
  }
}
