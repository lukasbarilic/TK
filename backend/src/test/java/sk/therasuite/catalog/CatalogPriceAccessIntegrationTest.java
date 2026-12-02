package sk.therasuite.catalog;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import sk.therasuite.TestUsers;
import sk.therasuite.TestcontainersConfig;

/** Obchodné oddelenie (bez PLAN_VIEW) vidí len kategórie izieb a platiteľov. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class CatalogPriceAccessIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder encoder;

  @BeforeEach
  void users() {
    jdbc.update(
        "delete from user_role where user_id in (select id from user_account where username in"
            + " ('test.sales', 'test.nic'))");
    jdbc.update("delete from user_account where username in ('test.sales', 'test.nic')");
    TestUsers.create(jdbc, encoder, "test.sales", "Heslo-na-test-1", false, "SALES");
    TestUsers.create(jdbc, encoder, "test.nic", "Heslo-na-test-1", false);
  }

  @Test
  void salesSeesCategoriesAndPayersOnly() throws Exception {
    var user = TestUsers.as(jdbc, "test.sales");
    mvc.perform(get("/api/catalog/room-categories").with(user)).andExpect(status().isOk());
    mvc.perform(get("/api/catalog/payers").with(user)).andExpect(status().isOk());
    for (String path : new String[] {"rooms", "buildings", "centres", "receptions"}) {
      mvc.perform(get("/api/catalog/" + path).with(user)).andExpect(status().isForbidden());
    }
  }

  @Test
  void userWithoutAnyRelevantPermissionIsForbidden() throws Exception {
    var user = TestUsers.as(jdbc, "test.nic");
    mvc.perform(get("/api/catalog/room-categories").with(user)).andExpect(status().isForbidden());
    mvc.perform(get("/api/catalog/payers").with(user)).andExpect(status().isForbidden());
  }

  @Test
  void anonymousIsUnauthorized() throws Exception {
    mvc.perform(get("/api/catalog/room-categories")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/catalog/payers")).andExpect(status().isUnauthorized());
  }
}
