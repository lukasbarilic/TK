package sk.therasuite.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V19 nad DB s migráciou V18 a existujúcimi (fiktívnymi) dátami. */
@Testcontainers
class PricingUpgradeFromV18Test {

  @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

  @Test
  void v19MigratesExistingV18Data() {
    PGSimpleDataSource ds = new PGSimpleDataSource();
    ds.setUrl(postgres.getJdbcUrl());
    ds.setUser(postgres.getUsername());
    ds.setPassword(postgres.getPassword());
    migrate(ds, "18");
    JdbcTemplate jdbc = new JdbcTemplate(ds);

    jdbc.update("insert into centre (code, name) values ('UPG', 'Ukážkové stredisko')");
    jdbc.update("insert into base_category (name) values ('Ukážková kategória') on conflict do nothing");
    jdbc.update(
        "insert into room_category (centre_id, base_category_id, code, name, bed_count)"
            + " select c.id, b.id, 'UPG1', 'Test', 2 from centre c, base_category b where c.code = 'UPG' order by b.id limit 1");
    jdbc.update("insert into price_list (name, valid_from) values ('Test', date '2026-01-01')");
    jdbc.update(
        "insert into price_season (price_list_id, code, name, date_from, date_to)"
            + " select id, 'S', 'S', date '2026-01-01', date '2026-12-31' from price_list");
    // rovnaká sadzba pre PER_BED aj PER_ROOM: po zrušení price_type by porušila unikátny kľúč
    for (String type : new String[] {"PER_BED", "PER_ROOM"}) {
      jdbc.update(
          "insert into price_rate (price_season_id, room_category_id, price_type, amount)"
              + " select s.id, c.id, ?, 50 from price_season s, room_category c where c.code = 'UPG1'",
          type);
    }
    jdbc.update(
        "insert into price_surcharge (price_list_id, code, type, amount, amount_kind, vat_rate)"
            + " select id, 'X', 'SINGLE_USE', 10, 'PER_NIGHT', 19 from price_list");
    jdbc.update(
        "insert into price_surcharge (price_list_id, code, type, amount, amount_kind, vat_rate)"
            + " select id, 'Y', 'EXTRA_BED', 10, 'PER_NIGHT', 19 from price_list");
    jdbc.update(
        "insert into price_discount (price_list_id, code, type, percent, age_from)"
            + " select id, 'SEN', 'SENIOR', 10, 71 from price_list");
    jdbc.update(
        "insert into price_discount_target (price_discount_id, room_category_id)"
            + " select d.id, c.id from price_discount d, room_category c where c.code = 'UPG1'");
    jdbc.update("insert into payer (code, name, type) values ('UPGP', 'Ukážková poisťovňa', 'INSURER')");
    jdbc.update(
        "insert into payer_coverage (payer_id, room_category_id, valid_from, amount_per_night, covers)"
            + " select p.id, c.id, date '2026-01-01', 40, 'PACKAGE' from payer p, room_category c"
            + " where p.code = 'UPGP' and c.code = 'UPG1'");

    migrate(ds, null);

    assertThat(jdbc.queryForObject("select count(*) from price_rate", Integer.class)).isEqualTo(1);
    assertThat(jdbc.queryForList("select type from price_surcharge", String.class))
        .containsExactly("EXTRA_BED");
    assertThat(jdbc.queryForObject("select age_group_code from price_discount", String.class))
        .isEqualTo("SENIOR");
    assertThat(jdbc.queryForObject("select count(*) from price_discount_target", Integer.class)).isZero();
    assertThat(jdbc.queryForObject("select count(*) from payer_coverage", Integer.class)).isZero();
  }

  private static void migrate(DataSource ds, String target) {
    var cfg = Flyway.configure().dataSource(ds).locations("classpath:db/migration");
    if (target != null) {
      cfg.target(target);
    }
    cfg.load().migrate();
  }
}
