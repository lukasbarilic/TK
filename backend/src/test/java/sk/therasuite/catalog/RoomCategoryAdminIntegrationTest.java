package sk.therasuite.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Správa kategórií izieb (TK-71). Všetky dáta sú fiktívne. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class RoomCategoryAdminIntegrationTest {

  private static int seq;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder encoder;

  private long centre;
  private long base;
  private String suffix;

  @BeforeEach
  void setUp() {
    user("rc.sales", "SALES");
    user("rc.admin", "ADMIN");
    user("rc.recep", "RECEPTIONIST");
    int n = ++seq;
    suffix = "RC" + n;
    centre =
        jdbc.queryForObject(
            "insert into centre (code, name) values (?, 'Test') returning id", Long.class, suffix);
    base =
        jdbc.queryForObject(
            "insert into base_category (name) values (?) returning id", Long.class, "Zákl " + suffix);
  }

  private void user(String username, String role) {
    if (Boolean.FALSE.equals(
        jdbc.queryForObject(
            "select count(*) > 0 from user_account where username = ?",
            Boolean.class,
            username))) {
      TestUsers.create(jdbc, encoder, username, "Heslo-na-test-1", false, role);
    }
  }

  private RequestPostProcessor as(String u) {
    return TestUsers.as(jdbc, u);
  }

  private ResultActions send(MockHttpServletRequestBuilder b, String user, String body)
      throws Exception {
    b.with(csrf()).with(as(user));
    if (body != null) {
      b.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return mvc.perform(b);
  }

  private String createBody(String code) {
    return "{\"centreId\":" + centre + ",\"baseCategoryId\":" + base + ",\"code\":\"" + code
        + "\",\"name\":\"Ukážková\",\"bedCount\":2}";
  }

  private long createAs(String user, String code) throws Exception {
    String json =
        send(post("/api/catalog/room-categories"), user, createBody(code))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) com.jayway.jsonpath.JsonPath.read(json, "$.id")).longValue();
  }

  @Test
  void salesAndAdminCanCreateAndSeeInList() throws Exception {
    long id = createAs("rc.sales", "SALES_1");
    createAs("rc.admin", "ADMIN_1");
    send(get("/api/catalog/room-categories"), "rc.sales", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id==" + id + ")].code").value("SALES_1"))
        .andExpect(jsonPath("$[?(@.id==" + id + ")].active").value(true));
  }

  @Test
  void withoutPermissionIsForbidden() throws Exception {
    send(post("/api/catalog/room-categories"), "rc.recep", createBody("NOPE"))
        .andExpect(status().isForbidden());
    send(get("/api/catalog/base-categories"), "rc.recep", null).andExpect(status().isForbidden());
    long id = createAs("rc.sales", "FORB");
    send(patch("/api/catalog/room-categories/" + id), "rc.recep", "{\"name\":\"X\"}")
        .andExpect(status().isForbidden());
  }

  @Test
  void catalogEditAloneIsEnough() throws Exception {
    jdbc.update(
        "delete from role_permission where permission_code = 'ROOM_CATEGORY_EDIT' and role_id ="
            + " (select id from role where code = 'ADMIN')");
    try {
      createAs("rc.admin", "CATONLY");
    } finally {
      jdbc.update(
          "insert into role_permission (role_id, permission_code) select id, 'ROOM_CATEGORY_EDIT'"
              + " from role where code = 'ADMIN'");
    }
  }

  @Test
  void duplicateCodeIgnoringCaseIs409AndPatchTooAndDeleteNotAllowed() throws Exception {
    long id = createAs("rc.sales", "DUP_A");
    long other = createAs("rc.sales", "DUP_B");
    send(post("/api/catalog/room-categories"), "rc.sales", createBody("DUP_A"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ROOM_CATEGORY_CODE_DUPLICATE"));
    send(patch("/api/catalog/room-categories/" + other), "rc.sales", "{\"code\":\"DUP_A\"}")
        .andExpect(status().isConflict());
    send(patch("/api/catalog/room-categories/" + other), "rc.sales", "{\"code\":\"DUP_C\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("DUP_C"));
    send(delete("/api/catalog/room-categories/" + id), "rc.sales", null)
        .andExpect(status().is4xxClientError());
  }

  @Test
  void invalidInputIs400() throws Exception {
    send(post("/api/catalog/room-categories"), "rc.sales", createBody("mala pismena"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    send(
            post("/api/catalog/room-categories"),
            "rc.sales",
            createBody("OK").replace("\"bedCount\":2", "\"bedCount\":0"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void deactivateReactivateAndBedCountRules() throws Exception {
    long id = createAs("rc.sales", "ACT");
    send(patch("/api/catalog/room-categories/" + id), "rc.sales", "{\"bedCount\":4}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bedCount").value(4));
    long reception =
        jdbc.queryForObject(
            "insert into reception (code, name) values (?, 'Recepcia') returning id",
            Long.class,
            suffix);
    long building =
        jdbc.queryForObject(
            "insert into building (centre_id, reception_id, code, name)"
                + " values (?, ?, 'B', 'Bud') returning id",
            Long.class,
            centre,
            reception);
    jdbc.update(
        "insert into room (building_id, number, category_id, regular_beds) values (?, '1', ?, 4)",
        building,
        id);
    send(patch("/api/catalog/room-categories/" + id), "rc.sales", "{\"bedCount\":3}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ROOM_CATEGORY_IN_USE"));
    send(patch("/api/catalog/room-categories/" + id), "rc.sales", "{\"active\":false}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));
    send(patch("/api/catalog/room-categories/" + id), "rc.sales", "{\"active\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(true));
    send(patch("/api/catalog/room-categories/999999999"), "rc.sales", "{\"active\":true}")
        .andExpect(status().isNotFound());
  }

  @Test
  void staleVersionIs409() throws Exception {
    long id = createAs("rc.sales", "VER");
    send(patch("/api/catalog/room-categories/" + id), "rc.sales", "{\"name\":\"A\",\"version\":99}")
        .andExpect(status().isConflict());
    send(patch("/api/catalog/room-categories/" + id), "rc.sales", "{\"name\":\"A\",\"version\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
  }

  @Test
  void baseCategoriesListsOnlyActive() throws Exception {
    long inactive =
        jdbc.queryForObject(
            "insert into base_category (name, active) values (?, false) returning id",
            Long.class,
            "Neaktívna " + suffix);
    send(get("/api/catalog/base-categories"), "rc.sales", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id==" + base + ")].name").value("Zákl " + suffix))
        .andExpect(jsonPath("$[?(@.id==" + inactive + ")]").isEmpty());
  }

  @Test
  void changeIsAudited() throws Exception {
    long id = createAs("rc.sales", "AUD");
    send(patch("/api/catalog/room-categories/" + id), "rc.sales", "{\"name\":\"Po zmene\"}")
        .andExpect(status().isOk());
    var ops =
        jdbc.queryForList(
            "select e.operation from audit_change c join audit_event e on e.id = c.audit_event_id"
                + " where c.entity_type = 'room_category' and c.entity_id = ? order by c.id",
            String.class,
            id);
    assertThat(ops).containsExactly("ROOM_CATEGORY_CREATE", "ROOM_CATEGORY_UPDATE");
  }

  @Test
  void migrationGrantsPermissionToAdminAndSalesOnly() {
    var roles =
        jdbc.queryForList(
            "select r.code from role_permission rp join role r on r.id = rp.role_id where"
                + " rp.permission_code = 'ROOM_CATEGORY_EDIT'",
            String.class);
    assertThat(roles).containsExactlyInAnyOrder("ADMIN", "SALES");
  }
}
