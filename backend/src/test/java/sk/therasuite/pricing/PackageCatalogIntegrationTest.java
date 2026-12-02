package sk.therasuite.pricing;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import sk.therasuite.TestUsers;
import sk.therasuite.TestcontainersConfig;

/** Katalóg aktívnych balíkov pre recepciu (TK-67). Všetky dáta sú fiktívne. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PackageCatalogIntegrationTest {

  private static final String PASSWORD = "Heslo-na-test-1";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder encoder;

  @BeforeEach
  void setUp() {
    jdbc.update("delete from package where code in ('CAT-ACT', 'CAT-OFF', 'CAT-ADD')");
    jdbc.update(
        "insert into package (code, name, kind, active) values ('CAT-ACT', 'Katalógový aktívny',"
            + " 'STANDARD', true), ('CAT-OFF', 'Katalógový vypnutý', 'STANDARD', false)");
    jdbc.update(
        "insert into package (code, name, kind, addon_type, active) values ('CAT-ADD',"
            + " 'Katalógový doplnok', 'ADDON', 'UPGRADE', true)");
  }

  private RequestPostProcessor user(String username, String role) {
    if (Boolean.FALSE.equals(
        jdbc.queryForObject(
            "select count(*) > 0 from user_account where username = ?", Boolean.class, username))) {
      TestUsers.create(jdbc, encoder, username, PASSWORD, false, role);
    }
    return TestUsers.as(jdbc, username);
  }

  @Test
  void receptionRolesGetActivePackagesWithoutPrices() throws Exception {
    for (String[] who :
        new String[][] {{"pc.recepcna", "RECEPTIONIST"}, {"pc.veduca", "RECEPTION_MANAGER"}}) {
      mvc.perform(get("/api/catalog/packages").with(user(who[0], who[1])))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$[*].code", hasItem("CAT-ACT")))
          .andExpect(jsonPath("$[*].code", hasItem("CAT-ADD")))
          .andExpect(jsonPath("$[*].code", not(hasItem("CAT-OFF"))))
          .andExpect(jsonPath("$[?(@.code=='CAT-ADD')].addonType").value(hasItem("UPGRADE")))
          .andExpect(jsonPath("$[0].id").exists())
          .andExpect(jsonPath("$[0].kind").exists())
          .andExpect(jsonPath("$[0].price").doesNotExist())
          .andExpect(jsonPath("$[0].items").doesNotExist())
          .andExpect(jsonPath("$[0].amount").doesNotExist());
    }
  }

  @Test
  void userWithoutPriceRightsGets403AndAnonymousGets401() throws Exception {
    mvc.perform(get("/api/catalog/packages").with(user("pc.ine", "DOCTOR")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    mvc.perform(get("/api/catalog/packages")).andExpect(status().isUnauthorized());
  }
}
