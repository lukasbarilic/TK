package sk.therasuite.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sk.therasuite.TestUsers;
import sk.therasuite.TestcontainersConfig;
import sk.therasuite.pricing.application.ReservationPriceService;
import sk.therasuite.shared.AuthenticatedUser;
import sk.therasuite.shared.application.ApiException;

/**
 * Kalkulácia karty (TK-58): garancia ceny, prepočet po zmene pobytu, zámok a zaúčtovanie, stale a
 * audit zmenených riadkov. Všetky dáta sú fiktívne; noci sú v roku 2031, aby cenníky testu
 * nezasahovali do iných testov.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class ReservationPriceIntegrationTest {

  private static final String PASSWORD = "Heslo-na-test-1";
  private static final String DAY = "2031-03-10";
  private static int seq;
  private final List<Long> cards = new ArrayList<>();
  private final List<Long> receptions = new ArrayList<>();

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder encoder;
  @Autowired ReservationPriceService priceService;
  @Autowired sk.therasuite.businessday.application.PriceStaleRule staleRule;

  /** Recepcia s obchodným dňom {@link #DAY}, izbou s dvoma lôžkami a cenníkom 50 € za noc. */
  private record Fx(long reception, long category, long bed1, long bed2, long priceList) {}

  @BeforeEach
  void archiveForeignLists() {
    jdbc.update("update price_list set status = 'ARCHIVED' where status = 'ACTIVE'");
  }

  @AfterEach
  void retire() {
    SecurityContextHolder.clearContext();
    for (long id : cards) {
      jdbc.update("update reservation set status = 'CANCELLED' where id = ?", id);
    }
    cards.clear();
    // otvorený obchodný deň v budúcnosti by ovplyvnil karty bez pobytu v iných testoch
    receptions.forEach(
        r -> jdbc.update("update business_day set status = 'CLOSED' where reception_id = ?", r));
    receptions.clear();
  }

  private Fx fx() {
    int n = ++seq;
    long centre =
        jdbc.queryForObject(
            "insert into centre (code, name) values ('PC" + n + "', 'Test') returning id",
            Long.class);
    long reception =
        jdbc.queryForObject(
            "insert into reception (code, name) values ('PCR" + n + "', 'Test') returning id",
            Long.class);
    long building =
        jdbc.queryForObject(
            "insert into building (centre_id, reception_id, code, name)"
                + " values (?, ?, 'B', 'Budova') returning id",
            Long.class,
            centre,
            reception);
    long base =
        jdbc.queryForObject(
            "insert into base_category (name) values ('PCK" + n + "') returning id", Long.class);
    long category =
        jdbc.queryForObject(
            "insert into room_category (centre_id, base_category_id, code, name, bed_count)"
                + " values (?, ?, 'K', 'Kat', 2) returning id",
            Long.class,
            centre,
            base);
    receptions.add(reception);
    jdbc.update(
        "insert into business_day (reception_id, business_date, status) values (?, ?::date, 'OPEN')",
        reception,
        DAY);
    long room =
        jdbc.queryForObject(
            "insert into room (building_id, number, category_id, regular_beds, extra_beds)"
                + " values (?, '1', ?, 2, 0) returning id",
            Long.class,
            building,
            category);
    long bed1 = bed(room, 1);
    long bed2 = bed(room, 2);
    long list = priceList("Cenník A " + n, "2031-01-01", category, "50.00");
    return new Fx(reception, category, bed1, bed2, list);
  }

  private long bed(long room, int number) {
    return jdbc.queryForObject(
        "insert into bed (room_id, bed_number, type) values (?, ?, 'REGULAR') returning id",
        Long.class,
        room,
        number);
  }

  /** Aktívny cenník od {@code validFrom} s jednou sezónou na rok 2031 a nočnou sadzbou. */
  private long priceList(String name, String validFrom, long category, String amount) {
    long list =
        jdbc.queryForObject(
            "insert into price_list (name, valid_from, valid_to, status)"
                + " values (?, ?::date, '2032-01-01', 'ACTIVE') returning id",
            Long.class,
            name,
            validFrom);
    long season =
        jdbc.queryForObject(
            "insert into price_season (price_list_id, code, name, date_from, date_to)"
                + " values (?, 'ALL', 'Celý rok', '2031-01-01', '2032-01-01') returning id",
            Long.class,
            list);
    jdbc.update(
        "insert into price_rate (price_season_id, room_category_id, amount, unit)"
            + " values (?, ?, ?::numeric, 'PER_NIGHT')",
        season,
        category,
        amount);
    return list;
  }

  private long payer() {
    return jdbc.queryForList("select id from payer where type = 'SELF' limit 1", Long.class)
        .stream()
        .findFirst()
        .orElseGet(() ->
            jdbc.queryForObject(
                "insert into payer (code, name, type) values ('PCP', 'Platca', 'SELF') returning id",
                Long.class));
  }

  private long card(Fx fx, String status, String arrival, String departure) {
    long id =
        jdbc.queryForObject(
            "insert into reservation (reservation_number, status, arrival_date, departure_date,"
                + " booked_category_id, payer_id) values (?, ?, ?::date, ?::date, ?, ?)"
                + " returning id",
            Long.class,
            "PC" + System.nanoTime(),
            status,
            arrival,
            departure,
            fx.category(),
            payer());
    cards.add(id);
    long client =
        jdbc.queryForObject(
            "insert into client (first_name, last_name, birth_date)"
                + " values ('Ukážka', 'Hosťovská', '1970-01-01') returning id",
            Long.class);
    jdbc.update(
        "insert into reservation_guest (reservation_id, client_id, primary_guest)"
            + " values (?, ?, true)",
        id,
        client);
    return id;
  }

  private void stay(long card, long bed, Fx fx, String from, String to) {
    jdbc.update(
        "insert into stay (reservation_id, bed_id, date_from, date_to, price_category_id)"
            + " values (?, ?, ?::date, ?::date, ?)",
        card,
        bed,
        from,
        to,
        fx.category());
  }

  private RequestPostProcessor manager() {
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select count(*) > 0 from user_account where username = ?",
            Boolean.class,
            "pc.veduca"))) {
      TestUsers.create(jdbc, encoder, "pc.veduca", PASSWORD, false, "RECEPTION_MANAGER");
    }
    return TestUsers.as(jdbc, "pc.veduca");
  }

  private long version(long card) {
    return jdbc.queryForObject("select version from reservation where id = ?", Long.class, card);
  }

  /** Zmena karty, ktorá spustí prepočet. */
  private void change(long card, String body) throws Exception {
    MvcResult r =
        mvc.perform(
                patch("/api/reservations/" + card)
                    .with(csrf())
                    .with(manager())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body.replace("VERSION", String.valueOf(version(card)))))
            .andReturn();
    assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(200);
  }

  private void touch(long card) throws Exception {
    change(card, "{\"version\":VERSION,\"lateCheckOut\":false}");
  }

  private MvcResult act(long card, String action, String extra) throws Exception {
    return mvc.perform(
            post("/api/reservations/" + card + "/" + action)
                .with(csrf())
                .with(manager())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(card) + extra + "}"))
        .andReturn();
  }

  private Map<String, Object> price(long card) {
    return jdbc.queryForMap("select * from reservation_price where reservation_id = ?", card);
  }

  private List<Map<String, Object>> lines(long card) {
    return jdbc.queryForList(
        "select l.* from reservation_price_line l join reservation_price p"
            + " on p.id = l.reservation_price_id where p.reservation_id = ? order by l.date_from, l.id",
        card);
  }

  private static BigDecimal money(Object v) {
    return ((BigDecimal) v).setScale(2);
  }

  private long changes(String entity) {
    return jdbc.queryForObject(
        "select count(*) from audit_change where entity_type = ?", Long.class, entity);
  }

  @Test
  void cardWithoutStayIsPricedProvisionallyFromBookedCategory() throws Exception {
    Fx fx = fx();
    long card = card(fx, "RESERVED", "2031-03-12", "2031-03-15");

    touch(card);

    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("150.00"));
    assertThat(price(card).get("stale")).isEqualTo(false);
    List<Map<String, Object>> lines = lines(card);
    assertThat(lines).hasSize(1);
    assertThat(lines.get(0).get("provisional")).isEqualTo(true);
    assertThat(lines.get(0).get("price_list_id")).isEqualTo(fx.priceList());
  }

  @Test
  void priceListChangeAfterCreationDoesNotChangePricedNights() throws Exception {
    Fx fx = fx();
    long card = card(fx, "RESERVED", "2031-03-12", "2031-03-15");
    touch(card);

    // nový cenník s vyššou sadzbou od neskoršieho dátumu platnosti
    long newList = priceList("Cenník B", "2031-02-01", fx.category(), "80.00");
    stay(card, fx.bed1(), fx, "2031-03-12", "2031-03-15");
    touch(card);

    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("150.00"));
    assertThat(lines(card)).allSatisfy(l -> {
      assertThat(l.get("price_list_id")).isEqualTo(fx.priceList());
      assertThat(l.get("provisional")).isEqualTo(false);
    });

    // predĺženie: pôvodné noci ostanú za 50 €, nové noci podľa aktuálneho cenníka (80 €)
    stay(card, fx.bed1(), fx, "2031-03-15", "2031-03-17");
    change(card, "{\"version\":VERSION,\"departureDate\":\"2031-03-17\"}");

    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("310.00"));
    assertThat(lines(card))
        .extracting(l -> l.get("price_list_id"))
        .containsExactly(fx.priceList(), newList);
  }

  @Test
  void shorteningAFixedPricePackageKeepsTheWholePrice() throws Exception {
    Fx fx = fx();
    long season =
        jdbc.queryForObject(
            "select id from price_season where price_list_id = ?", Long.class, fx.priceList());
    long pkg =
        jdbc.queryForObject(
            "insert into package (code, name, kind, min_nights) values ('PCPK" + seq
                + "', 'Demo týždeň', 'STANDARD', 5) returning id",
            Long.class);
    jdbc.update(
        "insert into price_rate (price_season_id, room_category_id, package_id, amount, unit, nights)"
            + " values (?, ?, ?, 300.00, 'PER_STAY', 7)",
        season,
        fx.category(),
        pkg);
    long card = card(fx, "RESERVED", "2031-03-12", "2031-03-19");
    jdbc.update(
        "insert into reservation_package (reservation_id, package_id, date_from, date_to)"
            + " values (?, ?, '2031-03-12', '2031-03-19')",
        card,
        pkg);
    stay(card, fx.bed1(), fx, "2031-03-12", "2031-03-19");
    touch(card);
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("300.00"));

    jdbc.update(
        "update stay set date_to = '2031-03-16' where reservation_id = ?", card);
    change(card, "{\"version\":VERSION,\"departureDate\":\"2031-03-16\"}");

    assertThat(price(card).get("stale")).isEqualTo(false);
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("300.00"));
  }

  @Test
  void recalculationAuditsOnlyChangedLines() throws Exception {
    Fx fx = fx();
    long card = card(fx, "RESERVED", "2031-03-12", "2031-03-15");
    stay(card, fx.bed1(), fx, "2031-03-12", "2031-03-15");
    touch(card);
    long before = changes("reservation_price_line");
    long linesBefore = lines(card).size();

    touch(card); // nič sa nezmenilo

    assertThat(changes("reservation_price_line")).isEqualTo(before);
    assertThat(lines(card)).hasSize((int) linesBefore);

    // Zmena kategórie pobytu zmení sadzbu len dotknutého pobytu: riadok sa nahradí.
    long other = priceCategory(fx, "70.00");
    jdbc.update(
        "update stay set price_category_id = ? where reservation_id = ?", other, card);
    touch(card);
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("210.00"));
    assertThat(changes("reservation_price_line")).isGreaterThan(before);
    assertThat(lines(card)).hasSize((int) linesBefore);
  }

  private long priceCategory(Fx fx, String amount) {
    long base =
        jdbc.queryForObject(
            "insert into base_category (name) values ('PCX" + (++seq) + "') returning id",
            Long.class);
    long centre =
        jdbc.queryForObject(
            "select centre_id from room_category where id = ?", Long.class, fx.category());
    long category =
        jdbc.queryForObject(
            "insert into room_category (centre_id, base_category_id, code, name, bed_count)"
                + " values (?, ?, 'X', 'Iná', 2) returning id",
            Long.class,
            centre,
            base);
    long season =
        jdbc.queryForObject(
            "select id from price_season where price_list_id = ?", Long.class, fx.priceList());
    jdbc.update(
        "insert into price_rate (price_season_id, room_category_id, amount, unit)"
            + " values (?, ?, ?::numeric, 'PER_NIGHT')",
        season,
        category,
        amount);
    return category;
  }

  @Test
  void missingRateMarksPriceStaleAndNeverFailsTheChange() throws Exception {
    Fx fx = fx();
    long card = card(fx, "RESERVED", "2031-03-12", "2031-03-15");
    touch(card);
    assertThat(price(card).get("stale")).isEqualTo(false);

    // pobyt v kategórii bez sadzby
    long noRate =
        jdbc.queryForObject(
            "insert into room_category (centre_id, base_category_id, code, name, bed_count)"
                + " select centre_id, base_category_id, 'N', 'Bez sadzby', 2 from room_category"
                + " where id = ? returning id",
            Long.class,
            fx.category());
    jdbc.update(
        "insert into stay (reservation_id, bed_id, date_from, date_to, price_category_id)"
            + " values (?, ?, '2031-03-12', '2031-03-15', ?)",
        card,
        fx.bed1(),
        noRate);
    touch(card);

    assertThat(price(card).get("stale")).isEqualTo(true);
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("150.00"));
    long staleCards =
        jdbc.queryForObject(
            "select count(*) from reservation_price p join reservation r on r.id = p.reservation_id"
                + " where p.stale and r.id = ?",
            Long.class,
            card);
    assertThat(staleCards).isEqualTo(1);
    assertThat(staleRule.evaluate(fx.reception(), java.time.LocalDate.parse(DAY)))
        .anyMatch(f -> f.reservationId() == card);
  }

  @Test
  void checkOutLocksPriceAndPostsRevenueByDays() throws Exception {
    Fx fx = fx();
    long card = card(fx, "CHECKED_IN", "2031-03-07", DAY);
    stay(card, fx.bed1(), fx, "2031-03-07", DAY);
    touch(card);
    assertThat(price(card).get("locked_at")).isNull();

    MvcResult r = act(card, "check-out", ",\"confirm\":[]");
    assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(200);

    assertThat(price(card).get("locked_at")).isNotNull();
    List<Map<String, Object>> days =
        jdbc.queryForList(
            "select d.* from reservation_price_day d join reservation_price p"
                + " on p.id = d.reservation_price_id where p.reservation_id = ? order by d.date",
            card);
    assertThat(days).hasSize(3).allSatisfy(d -> assertThat(d.get("posted_at")).isNotNull());
    assertThat(days.stream().map(d -> money(d.get("gross"))).reduce(BigDecimal.ZERO, BigDecimal::add))
        .isEqualTo(money(price(card).get("total")))
        .isEqualTo(new BigDecimal("150.00"));
  }

  @Test
  void cancellationLocksPriceWithZeroRevenue() throws Exception {
    Fx fx = fx();
    long card = card(fx, "RESERVED", "2031-03-12", "2031-03-15");
    stay(card, fx.bed1(), fx, "2031-03-12", "2031-03-15");
    touch(card);
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("150.00"));

    MvcResult r = act(card, "cancel", ",\"reason\":\"Test storna\"");
    assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(200);

    assertThat(price(card).get("locked_at")).isNotNull();
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("0.00"));
    assertThat(lines(card)).isEmpty();
    Long days =
        jdbc.queryForObject(
            "select count(*) from reservation_price_day d join reservation_price p"
                + " on p.id = d.reservation_price_id where p.reservation_id = ?",
            Long.class,
            card);
    assertThat(days).isZero();
  }

  @Test
  void lockedPriceChangesOnlyThroughOverrideWithReason() throws Exception {
    Fx fx = fx();
    long card = card(fx, "CHECKED_IN", "2031-03-07", DAY);
    stay(card, fx.bed1(), fx, "2031-03-07", DAY);
    touch(card);
    act(card, "check-out", ",\"confirm\":[]");
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("150.00"));

    // bežná zmena karty zamknutú cenu nemení
    jdbc.update("update price_rate set amount = 99.00 where price_season_id in"
        + " (select id from price_season where price_list_id = ?)", fx.priceList());
    touch(card);
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("150.00"));

    long managerId =
        jdbc.queryForObject("select id from user_account where username = 'pc.veduca'", Long.class);
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                new AuthenticatedUser(managerId, "pc.veduca"), null, List.of()));
    assertThatThrownBy(() -> priceService.overrideLockedPrice(card, " "))
        .isInstanceOf(ApiException.class);
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("150.00"));

    priceService.overrideLockedPrice(card, "Oprava cenníka po dohode s hosťom");
    assertThat(money(price(card).get("total"))).isEqualTo(new BigDecimal("297.00"));
    assertThat(price(card).get("locked_at")).isNotNull();
  }
}
