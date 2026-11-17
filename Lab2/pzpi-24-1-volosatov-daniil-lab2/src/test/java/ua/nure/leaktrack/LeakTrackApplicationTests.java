package ua.nure.leaktrack;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration"
})
@AutoConfigureMockMvc
class LeakTrackApplicationTests extends ApiTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment environment;

    @MockitoBean
    private JdbcTemplate jdbcTemplate;

    @Test
    void applicationStartsWithSafeSchemaConfigurationAndNoDefaultAccount() {
        assertThat(context.getBeansOfType(UserDetailsService.class)).isEmpty();
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(environment.getProperty("spring.sql.init.mode")).isEqualTo("never");
        assertThat(environment.getProperty("spring.jpa.open-in-view", Boolean.class)).isFalse();
    }

    @Test
    void healthIsPublicAndReportsSuccessfulDatabaseQuery() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).thenReturn(1);

        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("{\"status\":\"UP\",\"database\":\"UP\"}"));
    }

    @Test
    void unavailableDatabaseReturns503WithoutConnectionDetails() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class))
                .thenThrow(new DataAccessResourceFailureException("private connection details"));

        mockMvc.perform(get("/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().json("{\"status\":\"DOWN\",\"database\":\"DOWN\"}"))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("private connection details"))));
    }

    @Test
    void unexpectedQueryResultReportsDatabaseDown() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).thenReturn(null);

        mockMvc.perform(get("/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().json("{\"status\":\"DOWN\",\"database\":\"DOWN\"}"));
    }

    @Test
    void otherRoutesAreDeniedWithoutRedirectingToLogin() throws Exception {
        mockMvc.perform(get("/incidents"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Location"));
        mockMvc.perform(get("/login")).andExpect(status().isForbidden());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void otherRoutesRemainDeniedEvenForAnAuthenticatedUser() throws Exception {
        mockMvc.perform(get("/incidents")).andExpect(status().isForbidden());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void healthDoesNotPermitPostRequests() throws Exception {
        mockMvc.perform(post("/health").with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(jdbcTemplate);
    }
}