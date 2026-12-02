package ua.nure.leaktrack;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "LEAKTRACK_LAB3_DB_TESTS", matches = "(?i)true")
@SpringBootTest(properties = "leaktrack.bootstrap-admin.enabled=false")
@AutoConfigureMockMvc
class PostgresConnectivityTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void applicationStartsAgainstExistingPostgresDatabase() {
        assertThat(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT current_database()", String.class))
                .isEqualTo("leaktrack_lab3_db");
        assertThat(jdbcTemplate.queryForObject("SELECT current_schema()", String.class))
                .isEqualTo("public");
    }

    @Test
    void existingSchemaContainsAllApprovedTables() {
        Set<String> expected = Set.of(
                "building", "subscription_plan", "user", "building_subscription",
                "user_building_access", "zone", "detection_rule", "device", "incident",
                "incident_status_history", "resident_report", "sensor_reading",
                "work_order", "repair_record", "detection_evidence");

        assertThat(jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                """, String.class)).containsAll(expected);
    }

    @Test
    void healthChecksTheLiveDatabaseOverHttp() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\",\"database\":\"UP\"}"));
    }
}