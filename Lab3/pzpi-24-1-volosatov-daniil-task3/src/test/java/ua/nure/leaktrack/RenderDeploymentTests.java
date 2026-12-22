package ua.nure.leaktrack;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles("render")
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
        "spring.datasource.url=jdbc:postgresql://ep-example.eu-central-1.aws.neon.tech/leaktrack_db?currentSchema=public&sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory&connectTimeout=10&socketTimeout=30&tcpKeepAlive=true&channelBinding=require",
        "leaktrack.bootstrap-admin.enabled=false", "PORT=18081"
})
@AutoConfigureMockMvc
class RenderDeploymentTests extends ApiTestSupport {
    @Autowired MockMvc mvc;
    @Autowired Environment environment;
    @MockitoBean JdbcTemplate jdbc;
    @Test void profileKeepsSchemaAndSessionSecurityWithBoundedResources() {
        assertThat(environment.getProperty("server.port",Integer.class)).isEqualTo(18081);
        assertThat(environment.getProperty("server.address")).isEqualTo("0.0.0.0");
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(environment.getProperty("spring.sql.init.mode")).isEqualTo("never");
        assertThat(environment.getProperty("server.ssl.enabled",Boolean.class)).isFalse();
        assertThat(environment.getProperty("server.servlet.session.cookie.secure",Boolean.class)).isTrue();
        assertThat(environment.getProperty("server.servlet.session.cookie.http-only",Boolean.class)).isTrue();
        assertThat(environment.getProperty("server.servlet.session.cookie.same-site")).isEqualTo("lax");
        assertThat(environment.getProperty("server.forward-headers-strategy")).isEqualTo("none");
        assertThat(environment.getProperty("spring.datasource.hikari.maximum-pool-size",Integer.class)).isEqualTo(3);
        assertThat(environment.getProperty("spring.datasource.hikari.connection-timeout",Integer.class)).isEqualTo(10000);
        assertThat(environment.getProperty("server.tomcat.threads.max",Integer.class)).isEqualTo(25);
    }
    @Test void healthStillQueriesPostgresAndSetsDeploymentHsts() throws Exception {
        when(jdbc.queryForObject("SELECT 1",Integer.class)).thenReturn(1);
        mvc.perform(get("/health").header("X-Forwarded-Proto","https").header("Forwarded","for=127.0.0.1;proto=https"))
                .andExpect(status().isOk()).andExpect(header().string("Strict-Transport-Security","max-age=31536000"))
                .andExpect(jsonPath("$.database").value("UP"))
                .andExpect(result->assertThat(result.getRequest().isSecure()).isFalse());
    }
    @Test void unavailableDatabaseIsNotHiddenByTheDeploymentHealthCheck() throws Exception {
        when(jdbc.queryForObject("SELECT 1",Integer.class)).thenThrow(new DataAccessResourceFailureException("synthetic sensitive detail"));
        mvc.perform(get("/health")).andExpect(status().isServiceUnavailable())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("sensitive detail"))));
    }
    @Test void publicProxyDeploymentDoesNotBypassAuthenticationOrCsrf() throws Exception {
        mvc.perform(get("/api/v1/auth/me").header("X-Forwarded-For","127.0.0.1"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
    }
}
