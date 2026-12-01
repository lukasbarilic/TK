package sk.therasuite.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sk.therasuite.TestUsers;
import sk.therasuite.TestcontainersConfig;

/**
 * REST API ceny karty, krytia, balíkov a ponuky (TK-59): oprávnenia, jednotný formát chýb, limit
 * ručnej zľavy a audit čítania krytia. Všetky dáta sú fiktívne; noci sú v roku 2031.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PriceApiIntegrationTest {

  private static final String PASSWORD = "Heslo-na-test-1";
  private static int seq;
  private final List<Long> cards = new ArrayList<>();
  private final List<Long> receptions = new ArrayList<>();

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder encoder;

  private record Fx(long reception, long category, long card, long guest, long client) {}

  @BeforeEach
  void archiveForeignLists() {
    jdbc.update("update price_list set status = 'ARCHIVED' where status = 'ACTIVE'");
  }

  @AfterEach
  void retire() {
    cards.forEach(id -> jdbc.update("update reservation set status = 'CANCELLED' where id = ?", id));
    cards.clear();
    receptions.forEach(
        r -> jdbc.update("update business_day set status = 'CLOSED' where reception_id = ?", r));
    receptions.clear();
  }

  private Fx fx() {
    int n = ++seq;
    long centre =
        jdbc.queryForObject(
            "insert into centre (code, name) values ('PA" + n + "', 'Test') returning id",
            Long.class);
    long reception =
        jdbc.queryForObject(
            "insert into reception (code, name) values ('PAR" + n + "', 'Test') returning id",
            Long.class);
    jdbc.update(
        "insert into building (centre_id, reception_id, code, name) values (?, ?, 'B', 'Budova')",
        centre,
        reception);
    long base =
        jdbc.queryForObject(
            "insert into base_category (name) values ('PAK" + n + "') returning id", Long.class);
    long category =
        jdbc.queryForObject(
            "insert into room_category (centre_id, base_category_id, code, name, bed_count)"
                + " values (?, ?, 'K', 'Kat', 2) returning id",
            Long.class,
            centre,
            base);
    receptions.add(reception);
    jdbc.update(
        "insert into business_day (reception_id, business_date, status)"
            + " values (?, '2031-03-10'::date, 'OPEN')",
        reception);
    priceList("Cenník A " + n, "2031-01-01", category, "50.00");
    long payer = payer("SELF", "PAP");
    long card =
        jdbc.queryForObject(
            "insert into reservation (reservation_number, status, arrival_date, departure_date,"
                + " booked_category_id, payer_id) values (?, 'RESERVED', '2031-03-12'::date,"
                + " '2031-03-15'::date, ?, ?) returning id",
            Long.class,
            "PA" + System.nanoTime(),
            category,
            payer);
    cards.add(card);
    long client =
        jdbc.queryForObject(
            "insert into client (first_name, last_name, birth_date)"
                + " values ('Ukážka', 'Hosťovská', '1970-01-01') returning id",
            Long.class);
    long guest =
        jdbc.queryForObject(
            "insert into reservation_guest (reservation_id, client_id, primary_guest)"
                + " values (?, ?, true) returning id",
            Long.class,
            card,
            client);
    return new Fx(reception, category, card, guest, client);
  }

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

  private long payer(String type, String code) {
    return jdbc.queryForList("select id from payer where type = ? limit 1", Long.class, type)
        .stream()
        .findFirst()
        .orElseGet(
            () ->
                jdbc.queryForObject(
                    "insert into payer (code, name, type) values (?, 'Platca', ?) returning id",
                    Long.class,
                    code,
                    type));
  }

  private RequestPostProcessor user(String username, String role) {
    if (Boolean.FALSE.equals(
        jdbc.queryForObject(
            "select count(*) > 0 from user_account where username = ?",
            Boolean.class,
            username))) {
      TestUsers.create(jdbc, encoder, username, PASSWORD, false, role);
    }
    return TestUsers.as(jdbc, username);
  }

  private RequestPostProcessor reception() {
    return user("pa.recepcna", "RECEPTIONIST");
  }

  private RequestPostProcessor sales() {
    return user("pa.obchod", "SALES");
  }

  private ResultActions send(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b,
      RequestPostProcessor who,
      String body)
      throws Exception {
    b = b.with(csrf()).with(who);
    if (body != null) {
      b = b.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return mvc.perform(b);
  }

  private void calculate(Fx fx) throws Exception {
    send(post("/api/reservations/" + fx.card() + "/price/recalculate"), reception(), null)
        .andExpect(status().isOk());
  }

  @Test
  void recalculateCreatesPriceAndGetReturnsIt() throws Exception {
    Fx fx = fx();
    send(get("/api/reservations/" + fx.card() + "/price"), reception(), null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    send(post("/api/reservations/" + fx.card() + "/price/recalculate"), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(150.00))
        .andExpect(jsonPath("$.totalClient").value(150.00))
        .andExpect(jsonPath("$.stale").value(false))
        .andExpect(jsonPath("$.lines[0].provisional").value(true));

    send(get("/api/reservations/" + fx.card() + "/price"), sales(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(150.00))
        .andExpect(jsonPath("$.lines.length()").value(1));
  }

  @Test
  void permissionsFollowTheRoleMatrix() throws Exception {
    Fx fx = fx();
    calculate(fx);
    String base = "/api/reservations/" + fx.card();

    // Obchodné oddelenie: ponuka a cena áno, prepočet ani krytie nie
    send(post(base + "/price/recalculate"), sales(), null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    send(post(base + "/price/lock"), sales(), null).andExpect(status().isForbidden());
    send(post(base + "/price/reprice"), sales(), null).andExpect(status().isForbidden());
    send(post(base + "/price/manual-lines"), sales(),
            "{\"type\":\"SURCHARGE\",\"amount\":5,\"note\":\"x\"}")
        .andExpect(status().isForbidden());
    send(get(base + "/packages"), sales(), null).andExpect(status().isForbidden());
    send(get(base + "/guests/" + fx.guest() + "/coverage"), sales(), null)
        .andExpect(status().isForbidden());
    send(post("/api/pricing/quote"), sales(), quote(fx, "")).andExpect(status().isOk());

    // bez prihlásenia sa API neotvorí
    mvc.perform(get(base + "/price")).andExpect(status().isUnauthorized());
  }

  @Test
  void previewShowsDifferenceWithoutSaving() throws Exception {
    Fx fx = fx();
    calculate(fx);
    // nový cenník s vyššou sadzbou: náhľad s aktuálnymi cenníkmi ukáže rozdiel, nič sa neuloží
    priceList("Cenník B", "2031-02-01", fx.category(), "60.00");
    String base = "/api/reservations/" + fx.card() + "/price";

    send(post(base + "/preview"), reception(), "{\"currentPriceLists\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.previousTotal").value(150.00))
        .andExpect(jsonPath("$.price.total").value(180.00))
        .andExpect(jsonPath("$.difference").value(30.00));
    send(post(base + "/preview"), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.difference").value(0));

    send(get(base), reception(), null).andExpect(jsonPath("$.total").value(150.00));
  }

  @Test
  void repriceAppliesCurrentPriceListsAndReturnsDifference() throws Exception {
    Fx fx = fx();
    calculate(fx);
    priceList("Cenník B", "2031-02-01", fx.category(), "60.00");
    String base = "/api/reservations/" + fx.card() + "/price";

    send(post(base + "/recalculate"), reception(), null)
        .andExpect(jsonPath("$.total").value(150.00));
    send(post(base + "/reprice"), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.price.total").value(180.00))
        .andExpect(jsonPath("$.previousTotal").value(150.00))
        .andExpect(jsonPath("$.difference").value(30.00));
    send(get(base), reception(), null).andExpect(jsonPath("$.total").value(180.00));
  }

  @Test
  void lockBlocksChangesUntilUnlocked() throws Exception {
    Fx fx = fx();
    calculate(fx);
    String base = "/api/reservations/" + fx.card() + "/price";

    send(post(base + "/lock"), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.locked").value(true));
    send(post(base + "/recalculate"), reception(), null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PRICE_LOCKED"));
    send(post(base + "/manual-lines"), reception(),
            "{\"type\":\"SURCHARGE\",\"amount\":5,\"note\":\"x\"}")
        .andExpect(status().isConflict());
    send(put("/api/reservations/" + fx.card() + "/packages"), reception(), "{\"packages\":[]}")
        .andExpect(status().isConflict());

    send(post(base + "/unlock"), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.locked").value(false));
    send(post(base + "/recalculate"), reception(), null).andExpect(status().isOk());
  }

  @Test
  void manualLineNeedsReasonAndRespectsRoleLimit() throws Exception {
    Fx fx = fx();
    calculate(fx);
    String base = "/api/reservations/" + fx.card() + "/price";

    send(post(base + "/manual-lines"), reception(), "{\"type\":\"DISCOUNT\",\"percent\":5}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    send(post(base + "/manual-lines"), reception(),
            "{\"type\":\"DISCOUNT\",\"percent\":11,\"note\":\"Nad limit\"}")
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("DISCOUNT_LIMIT_EXCEEDED"));

    String created =
        send(post(base + "/manual-lines"), reception(),
                "{\"type\":\"DISCOUNT\",\"percent\":10,\"note\":\"Reklamácia\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.totalClient").value(135.00))
            .andReturn()
            .getResponse()
            .getContentAsString();
    int lineId = ((java.util.List<Integer>) JsonPath.read(created, "$.lines[?(@.kind=='MANUAL')].id")).get(0);

    // prepočet ručný riadok zachová
    send(post(base + "/recalculate"), reception(), null)
        .andExpect(jsonPath("$.total").value(135.00));

    // vedúca recepcie má limit 100 %
    send(post(base + "/manual-lines"), user("pa.veduca", "RECEPTION_MANAGER"),
            "{\"type\":\"DISCOUNT\",\"percent\":20,\"note\":\"Dohoda s vedením\"}")
        .andExpect(status().isCreated());

    send(delete(base + "/manual-lines/" + lineId), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(120.00));
    send(delete(base + "/manual-lines/" + lineId), reception(), null)
        .andExpect(status().isNotFound());
  }

  @Test
  void coverageCrudRecalculatesAndAuditsReadAsContact() throws Exception {
    Fx fx = fx();
    long insurer = payer("INSURER", "PAI");
    String url = "/api/reservations/" + fx.card() + "/guests/" + fx.guest() + "/coverage";
    String body =
        "{\"payerId\":" + insurer
            + ",\"approvalNo\":\"XX-0001\",\"dateFrom\":\"2031-03-12\",\"dateTo\":\"2031-03-14\"}";

    send(get(url), reception(), null).andExpect(status().isNotFound());
    send(put(url), reception(), body)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approvalNo").value("XX-0001"))
        .andExpect(jsonPath("$.guestId").value(fx.guest()));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from reservation_price where reservation_id = ?",
                Long.class,
                fx.card()))
        .isEqualTo(1);

    send(put(url), reception(), body.replace("2031-03-14", "2031-03-12"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    send(put(url), reception(), body.replace(String.valueOf(insurer), String.valueOf(payer("SELF", "PAP"))))
        .andExpect(status().isBadRequest());
    send(put(url), reception(), "{\"approvalNo\":\"x\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors").isArray());

    send(get(url), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dateTo").value("2031-03-14"));
    Long audited =
        jdbc.queryForObject(
            "select count(*) from audit_subject_access where client_id = ? and data_scope = 'CONTACT'",
            Long.class,
            fx.client());
    assertThat(audited).isEqualTo(1);

    send(delete(url), reception(), null).andExpect(status().isNoContent());
    send(get(url), reception(), null).andExpect(status().isNotFound());
    send(get("/api/reservations/" + fx.card() + "/guests/999999999/coverage"), reception(), null)
        .andExpect(status().isNotFound());
  }

  @Test
  void packagesAreReplacedByTheSavedList() throws Exception {
    Fx fx = fx();
    long pkg =
        jdbc.queryForObject(
            "insert into package (code, name) values ('PA-" + fx.card() + "', 'Ukážkový') returning id",
            Long.class);
    String url = "/api/reservations/" + fx.card() + "/packages";
    jdbc.update(
        "insert into reservation_package (reservation_id, package_id, date_from, date_to, source)"
            + " values (?, ?, '2031-03-12'::date, '2031-03-15'::date, 'AUTO')",
        fx.card(),
        pkg);

    send(get(url), reception(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].source").value("AUTO"));

    String confirm =
        "{\"packages\":[{\"packageId\":" + pkg + ",\"dateFrom\":\"2031-03-12\",\"dateTo\":\"2031-03-15\"}]}";
    send(put(url), reception(), confirm)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].source").value("MANUAL"));

    send(put(url), reception(),
            "{\"packages\":[{\"packageId\":" + pkg + ",\"dateFrom\":\"2031-03-10\",\"dateTo\":\"2031-03-15\"}]}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    send(put(url), reception(), "{\"packages\":[]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }

  private String quote(Fx fx, String extra) {
    return "{\"receptionId\":" + fx.reception() + ",\"categoryId\":" + fx.category()
        + ",\"dateFrom\":\"2031-03-12\",\"dateTo\":\"2031-03-15\","
        + "\"guests\":[{\"birthDate\":\"1970-01-01\"}]" + extra + "}";
  }

  @Test
  void quotePricesTermBeforeCardExists() throws Exception {
    Fx fx = fx();

    send(post("/api/pricing/quote"), reception(), quote(fx, ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.reservationId").doesNotExist())
        .andExpect(jsonPath("$.total").value(150.00))
        .andExpect(jsonPath("$.totalPayer").value(0));
    send(post("/api/pricing/quote"), reception(),
            quote(fx, "").replace("\"guests\":[{\"birthDate\":\"1970-01-01\"}]", "\"guests\":[]"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    send(post("/api/pricing/quote"), reception(),
            quote(fx, "").replace("2031-03-12", "2040-03-12").replace("2031-03-15", "2040-03-15"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("NO_PRICE_LIST"));
  }
}
