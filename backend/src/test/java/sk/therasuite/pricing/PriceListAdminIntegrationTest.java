package sk.therasuite.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sk.therasuite.TestUsers;
import sk.therasuite.TestcontainersConfig;

/**
 * Správa cenníkov, balíkov, úhrad a vekových skupín (TK-60): oprávnenia podľa matice rolí,
 * aktivácia s kontrolou úplnosti, prekrytia a rozpisu balíka, zákaz úpravy aktívneho cenníka a
 * audit s hodnotami pred a po. Všetky dáta sú fiktívne.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PriceListAdminIntegrationTest {

  private static final String PASSWORD = "Heslo-na-test-1";
  private static int seq;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder encoder;

  private long category;

  @BeforeEach
  void setUp() {
    retire();
    int n = ++seq;
    long centre =
        jdbc.queryForObject(
            "insert into centre (code, name) values ('PL" + n + "', 'Test') returning id",
            Long.class);
    long base =
        jdbc.queryForObject(
            "insert into base_category (name) values ('PLK" + n + "') returning id", Long.class);
    category =
        jdbc.queryForObject(
            "insert into room_category (centre_id, base_category_id, code, name, bed_count)"
                + " values (?, ?, 'K', 'Kat', 2) returning id",
            Long.class,
            centre,
            base);
  }

  @AfterEach
  void retire() {
    jdbc.update("update price_list set status = 'ARCHIVED' where status = 'ACTIVE'");
  }

  private RequestPostProcessor user(String username, String role) {
    if (Boolean.FALSE.equals(
        jdbc.queryForObject(
            "select count(*) > 0 from user_account where username = ?", Boolean.class, username))) {
      TestUsers.create(jdbc, encoder, username, PASSWORD, false, role);
    }
    return TestUsers.as(jdbc, username);
  }

  private RequestPostProcessor sales() {
    return user("pl.obchod", "SALES");
  }

  private ResultActions send(MockHttpServletRequestBuilder b, RequestPostProcessor who, String body)
      throws Exception {
    b = b.with(csrf()).with(who);
    if (body != null) {
      b = b.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return mvc.perform(b);
  }

  private long id(ResultActions r) throws Exception {
    return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id"))
        .longValue();
  }

  private long createList(String name, String from, String to) throws Exception {
    return id(
        send(
                post("/api/price-lists"),
                sales(),
                "{\"name\":\""
                    + name
                    + "\",\"validFrom\":\""
                    + from
                    + "\""
                    + (to == null ? "" : ",\"validTo\":\"" + to + "\"")
                    + "}")
            .andExpect(status().isCreated()));
  }

  /** Cenník s jednou sezónou na celé obdobie a nočnou sadzbou pre kategóriu. */
  private long completeList(String name, String from, String to) throws Exception {
    long list = createList(name, from, to);
    send(
            put("/api/price-lists/" + list + "/seasons"),
            sales(),
            "{\"items\":[{\"code\":\"ALL\",\"name\":\"Celý rok\",\"dateFrom\":\""
                + from
                + "\",\"dateTo\":\""
                + (to == null ? "2099-01-01" : to)
                + "\"}]}")
        .andExpect(status().isOk());
    long season =
        ((Number)
                JsonPath.read(
                    send(get("/api/price-lists/" + list + "/seasons"), sales(), null)
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                    "$[0].id"))
            .longValue();
    send(
            put("/api/price-lists/" + list + "/rates"),
            sales(),
            "{\"items\":[{\"seasonId\":"
                + season
                + ",\"roomCategoryId\":"
                + category
                + ",\"amount\":50.00,\"unit\":\"PER_NIGHT\",\"vatRate\":19.00}]}")
        .andExpect(status().isOk());
    return list;
  }

  @Test
  void onlySalesRoleManagesPriceLists() throws Exception {
    send(get("/api/price-lists"), sales(), null).andExpect(status().isOk());
    for (String[] who :
        new String[][] {{"pl.recepcna", "RECEPTIONIST"}, {"pl.veduca", "RECEPTION_MANAGER"}}) {
      RequestPostProcessor u = user(who[0].replace(' ', '.'), who[1]);
      send(get("/api/price-lists"), u, null)
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("FORBIDDEN"));
      send(post("/api/price-lists"), u, "{\"name\":\"X\",\"validFrom\":\"2040-01-01\"}")
          .andExpect(status().isForbidden());
      send(get("/api/packages"), u, null).andExpect(status().isForbidden());
      send(get("/api/age-groups"), u, null).andExpect(status().isForbidden());
      send(put("/api/age-groups"), u, "{\"items\":[]}").andExpect(status().isForbidden());
    }
    mvc.perform(get("/api/price-lists")).andExpect(status().isUnauthorized());
  }

  @Test
  void activationOfIncompleteListReturnsClearError() throws Exception {
    long list = createList("Prázdny cenník", "2040-01-01", "2041-01-01");
    send(post("/api/price-lists/" + list + "/activate"), sales(), null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PRICE_LIST_INCOMPLETE"))
        .andExpect(jsonPath("$.problems[0]").value("Cenník nemá žiadnu sezónu."));

    // sezóna pokrýva len časť platnosti a pre druhú sezónu chýba sadzba
    long second = completeList("Neúplný cenník", "2040-01-01", "2041-01-01");
    send(
            put("/api/price-lists/" + second + "/seasons"),
            sales(),
            "{\"items\":[{\"code\":\"JAR\",\"name\":\"Jar\",\"dateFrom\":\"2040-01-01\","
                + "\"dateTo\":\"2040-06-01\"},{\"code\":\"JESEN\",\"name\":\"Jeseň\","
                + "\"dateFrom\":\"2040-06-01\",\"dateTo\":\"2040-09-01\"}]}")
        .andExpect(status().isOk());
    send(post("/api/price-lists/" + second + "/activate"), sales(), null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PRICE_LIST_INCOMPLETE"))
        .andExpect(
            jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("do konca platnosti")));
    assertThat(statusOf(second)).isEqualTo("DRAFT");
  }

  @Test
  void activationOfOverlappingListIsRejected() throws Exception {
    long first = completeList("Cenník 2040", "2040-01-01", "2041-01-01");
    send(post("/api/price-lists/" + first + "/activate"), sales(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ACTIVE"));

    long overlapping = completeList("Cenník prekryv", "2040-06-01", "2042-01-01");
    send(post("/api/price-lists/" + overlapping + "/activate"), sales(), null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PRICE_LIST_OVERLAP"))
        .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Cenník 2040")));

    long following = completeList("Cenník nadväzujúci", "2041-01-01", "2042-01-01");
    send(post("/api/price-lists/" + following + "/activate"), sales(), null)
        .andExpect(status().isOk());
  }

  @Test
  void activationRejectsPackageBreakdownAboveItsPrice() throws Exception {
    long list = completeList("Cenník balíky", "2040-01-01", "2041-01-01");
    long pkg =
        id(
            send(
                    post("/api/packages"),
                    sales(),
                    "{\"code\":\"PB" + seq + "\",\"name\":\"Ukážkový balík\",\"boardType\":\"HB\"}")
                .andExpect(status().isCreated()));
    send(
            put("/api/packages/" + pkg + "/items"),
            sales(),
            "{\"items\":[{\"serviceCode\":\"STRAVA\",\"name\":\"Polpenzia\",\"part\":\"FOOD\","
                + "\"allocatedAmount\":80.00,\"vatRate\":19.00,\"unit\":\"PER_PERSON\","
                + "\"frequency\":\"PER_NIGHT\"}]}")
        .andExpect(status().isOk());
    long season =
        ((Number)
                JsonPath.read(
                    send(get("/api/price-lists/" + list + "/seasons"), sales(), null)
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                    "$[0].id"))
            .longValue();
    String plain =
        "{\"seasonId\":"
            + season
            + ",\"roomCategoryId\":"
            + category
            + ",\"amount\":50.00,\"unit\":\"PER_NIGHT\",\"vatRate\":19.00}";
    String packaged =
        "{\"seasonId\":"
            + season
            + ",\"roomCategoryId\":"
            + category
            + ",\"packageId\":"
            + pkg
            + ",\"amount\":60.00,\"unit\":\"PER_NIGHT\",\"vatRate\":19.00}";
    send(
            put("/api/price-lists/" + list + "/rates"),
            sales(),
            "{\"items\":[" + plain + "," + packaged + "]}")
        .andExpect(status().isOk());

    send(post("/api/price-lists/" + list + "/activate"), sales(), null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PRICE_LIST_PACKAGE_BREAKDOWN"))
        .andExpect(
            jsonPath("$.problems[0]").value(org.hamcrest.Matchers.containsString("PB" + seq)));

    // po oprave rozpisu (strava 18 € pod cenou balíka) sa cenník aktivuje a balík sa zamkne
    send(
            put("/api/packages/" + pkg + "/items"),
            sales(),
            "{\"items\":[{\"serviceCode\":\"STRAVA\",\"name\":\"Polpenzia\",\"part\":\"FOOD\","
                + "\"allocatedAmount\":18.00,\"vatRate\":19.00,\"unit\":\"PER_PERSON\","
                + "\"frequency\":\"PER_NIGHT\"}]}")
        .andExpect(status().isOk());
    send(post("/api/price-lists/" + list + "/activate"), sales(), null).andExpect(status().isOk());
    send(put("/api/packages/" + pkg + "/items"), sales(), "{\"items\":[]}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PACKAGE_IN_ACTIVE_LIST"));
  }

  @Test
  void activeListCannotBeEditedOnlyCopied() throws Exception {
    long list = completeList("Aktívny cenník", "2040-01-01", "2041-01-01");
    send(post("/api/price-lists/" + list + "/activate"), sales(), null).andExpect(status().isOk());

    send(patch("/api/price-lists/" + list), sales(), "{\"name\":\"Zmena\"}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PRICE_LIST_NOT_EDITABLE"));
    for (String part : new String[] {"seasons", "rates", "modifiers", "surcharges", "discounts"}) {
      send(put("/api/price-lists/" + list + "/" + part), sales(), "{\"items\":[]}")
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("PRICE_LIST_NOT_EDITABLE"));
    }
    send(post("/api/price-lists/" + list + "/activate"), sales(), null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PRICE_LIST_NOT_EDITABLE"));

    long copy =
        id(
            send(post("/api/price-lists/" + list + "/copy"), sales(), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.name").value("Aktívny cenník (kópia)")));
    send(get("/api/price-lists/" + copy + "/seasons"), sales(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1));
    send(get("/api/price-lists/" + copy + "/rates"), sales(), null)
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].amount").value(50.00));
    send(patch("/api/price-lists/" + copy), sales(), "{\"name\":\"Upravená kópia\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Upravená kópia"));
    send(get("/api/price-lists/" + list), sales(), null)
        .andExpect(jsonPath("$.name").value("Aktívny cenník"));

    send(post("/api/price-lists/" + list + "/archive"), sales(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ARCHIVED"));
    send(post("/api/price-lists/" + list + "/archive"), sales(), null)
        .andExpect(status().isConflict());
  }

  @Test
  void changeIsAuditedWithValuesBeforeAndAfter() throws Exception {
    long list = createList("Cenník pred", "2040-01-01", "2041-01-01");
    send(patch("/api/price-lists/" + list), sales(), "{\"name\":\"Cenník po\"}")
        .andExpect(status().isOk());

    Map<String, Object> change =
        jdbc.queryForMap(
            "select c.change_type, c.before_state::text b, c.after_state::text a, c.changed_fields::text f,"
                + " e.operation, e.username from audit_change c join audit_event e on e.id = c.audit_event_id"
                + " where c.entity_type = 'price_list' and c.entity_id = ? and c.change_type = 'UPDATE'",
            list);
    assertThat(change.get("operation")).isEqualTo("PRICE_LIST_UPDATE");
    assertThat(change.get("username")).isEqualTo("pl.obchod");
    assertThat(change.get("b").toString()).contains("Cenník pred");
    assertThat(change.get("a").toString()).contains("Cenník po");
    assertThat(change.get("f").toString()).contains("name");
  }

  @Test
  void validationErrorsUseUnifiedFormat() throws Exception {
    long list = createList("Validácia", "2040-01-01", "2041-01-01");
    send(post("/api/price-lists"), sales(), "{\"name\":\"\",\"validFrom\":\"2040-01-01\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    send(
            post("/api/price-lists"),
            sales(),
            "{\"name\":\"X\",\"validFrom\":\"2040-01-01\",\"validTo\":\"2040-01-01\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    send(
            put("/api/price-lists/" + list + "/seasons"),
            sales(),
            "{\"items\":[{\"code\":\"A\",\"name\":\"A\",\"dateFrom\":\"2040-03-01\",\"dateTo\":\"2040-02-01\"}]}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    send(
            put("/api/price-lists/" + list + "/rates"),
            sales(),
            "{\"items\":[{\"seasonId\":1,\"roomCategoryId\":"
                + category
                + ",\"amount\":-1,\"unit\":\"PER_NIGHT\",\"vatRate\":19}]}")
        .andExpect(status().isBadRequest());
    send(get("/api/price-lists/999999999"), sales(), null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void modifiersSurchargesDiscountsAndCopyRoundTrip() throws Exception {
    long list = completeList("Pravidlá", "2040-01-01", "2041-01-01");
    send(
            put("/api/price-lists/" + list + "/modifiers"),
            sales(),
            "{\"items\":[{\"ageGroupCode\":\"CHILD\",\"bedType\":\"EXTRA\",\"kind\":\"FIXED_PRICE\","
                + "\"value\":20.00,\"priority\":1}]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].ageGroupCode").value("CHILD"));
    send(
            put("/api/price-lists/" + list + "/modifiers"),
            sales(),
            "{\"items\":[{\"ageGroupCode\":\"NEEXISTUJE\",\"kind\":\"PERCENT\",\"value\":-10}]}")
        .andExpect(status().isBadRequest());
    send(
            put("/api/price-lists/" + list + "/surcharges"),
            sales(),
            "{\"items\":[{\"code\":\"PRISTELKA\",\"type\":\"EXTRA_BED\",\"amount\":10.00,"
                + "\"amountKind\":\"PER_NIGHT\",\"vatRate\":19.00}]}")
        .andExpect(status().isOk());
    long pkg =
        id(
            send(
                    post("/api/packages"),
                    sales(),
                    "{\"code\":\"PD" + seq + "\",\"name\":\"Zľavový balík\"}")
                .andExpect(status().isCreated()));
    send(
            put("/api/price-lists/" + list + "/discounts"),
            sales(),
            "{\"items\":[{\"code\":\"DLHY\",\"type\":\"LENGTH\",\"percent\":10,\"minNights\":7,"
                + "\"packageIds\":["
                + pkg
                + "],\"plainAccommodation\":true}]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].plainAccommodation").value(true))
        .andExpect(jsonPath("$[0].packageIds[0]").value(pkg));
    send(
            put("/api/price-lists/" + list + "/discounts"),
            sales(),
            "{\"items\":[{\"code\":\"ZLA\",\"type\":\"LENGTH\",\"percent\":10,\"amount\":5}]}")
        .andExpect(status().isBadRequest());

    long copy =
        id(
            send(post("/api/price-lists/" + list + "/copy"), sales(), null)
                .andExpect(status().isCreated()));
    send(get("/api/price-lists/" + copy + "/modifiers"), sales(), null)
        .andExpect(jsonPath("$[0].value").value(20.00));
    send(get("/api/price-lists/" + copy + "/surcharges"), sales(), null)
        .andExpect(jsonPath("$[0].code").value("PRISTELKA"));
    send(get("/api/price-lists/" + copy + "/discounts"), sales(), null)
        .andExpect(jsonPath("$[0].packageIds[0]").value(pkg))
        .andExpect(jsonPath("$[0].plainAccommodation").value(true));
  }

  @Test
  void packagesAgeGroupsAndPayerCoverage() throws Exception {
    String code = "PC" + seq;
    long covered =
        id(
            send(
                    post("/api/packages"),
                    sales(),
                    "{\"code\":\""
                        + code
                        + "\",\"name\":\"Hradený balík\",\"kind\":\"COVERED\","
                        + "\"minNights\":7,\"proceduresPerDay\":3}")
                .andExpect(status().isCreated()));
    send(post("/api/packages"), sales(), "{\"code\":\"" + code + "\",\"name\":\"Duplicita\"}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PACKAGE_CODE_EXISTS"));
    send(
            post("/api/packages"),
            sales(),
            "{\"code\":\"X"
                + seq
                + "\",\"name\":\"Zlý\",\"kind\":\"STANDARD\",\"addonType\":\"UPGRADE\"}")
        .andExpect(status().isBadRequest());
    send(
            patch("/api/packages/" + covered),
            sales(),
            "{\"name\":\"Hradený balík 2\",\"active\":false}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false))
        .andExpect(jsonPath("$.minNights").value(7));

    long payer =
        jdbc.queryForObject(
            "insert into payer (code, name, type) values ('PLP"
                + seq
                + "', 'Ukážková poisťovňa', 'INSURER') returning id",
            Long.class);
    String item =
        "{\"packageId\":"
            + covered
            + ",\"roomCategoryId\":"
            + category
            + ",\"validFrom\":\"2040-01-01\",\"validTo\":\"2041-01-01\",\"amountPerNight\":88.50}";
    send(put("/api/payers/" + payer + "/coverage"), sales(), "{\"items\":[" + item + "]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].amountPerNight").value(88.50));
    send(get("/api/payers/" + payer + "/coverage"), sales(), null)
        .andExpect(jsonPath("$.length()").value(1));
    send(
            put("/api/payers/" + payer + "/coverage"),
            sales(),
            "{\"items\":[" + item + "," + item + "]}")
        .andExpect(status().isBadRequest());
    long self =
        jdbc.queryForObject(
            "insert into payer (code, name, type) values ('PLS"
                + seq
                + "', 'Samoplatca', 'SELF') returning id",
            Long.class);
    send(put("/api/payers/" + self + "/coverage"), sales(), "{\"items\":[]}")
        .andExpect(status().isBadRequest());

    send(get("/api/age-groups"), sales(), null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.code=='CHILD')].ageTo").value(17));
    String groups =
        "{\"items\":[{\"code\":\"INFANT\",\"name\":\"Batoľa\",\"ageFrom\":0,\"ageTo\":2},"
            + "{\"code\":\"CHILD\",\"name\":\"Dieťa\",\"ageFrom\":0,\"ageTo\":17},"
            + "{\"code\":\"SENIOR\",\"name\":\"Senior\",\"ageFrom\":71}]}";
    send(put("/api/age-groups"), sales(), groups)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3));
    send(
            put("/api/age-groups"),
            sales(),
            "{\"items\":[{\"code\":\"BAD\",\"name\":\"Zlá\",\"ageFrom\":10,\"ageTo\":5}]}")
        .andExpect(status().isBadRequest());
    // zrušenie skupiny, ktorú nikto nepoužíva, prejde; použitú nie
    send(
            put("/api/age-groups"),
            sales(),
            groups.replace(
                "{\"code\":\"INFANT\",\"name\":\"Batoľa\",\"ageFrom\":0,\"ageTo\":2},", ""))
        .andExpect(status().isOk());
    long list = completeList("Skupiny", "2040-01-01", "2041-01-01");
    send(
            put("/api/price-lists/" + list + "/modifiers"),
            sales(),
            "{\"items\":[{\"ageGroupCode\":\"SENIOR\",\"kind\":\"PERCENT\",\"value\":-10}]}")
        .andExpect(status().isOk());
    send(
            put("/api/age-groups"),
            sales(),
            "{\"items\":[{\"code\":\"CHILD\",\"name\":\"Dieťa\",\"ageFrom\":0,\"ageTo\":17}]}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("AGE_GROUP_IN_USE"));
  }

  private String statusOf(long list) {
    return jdbc.queryForObject("select status from price_list where id = ?", String.class, list);
  }
}
