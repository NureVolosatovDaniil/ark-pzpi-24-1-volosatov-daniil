package ua.nure.leaktrack.config;

import java.util.Set;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import ua.nure.leaktrack.service.DatabaseTarget;

@Configuration(proxyBeanMethods = false)
public class DatabaseSafetyConfiguration {
    @Bean
    static BeanFactoryPostProcessor dedicatedDatabaseGuard(Environment environment) {
        return factory -> {
            String url = environment.getRequiredProperty("spring.datasource.url");
            if (environment.acceptsProfiles(Profiles.of("render"))) {
                DatabaseTarget.remote(url, Set.of("leaktrack_db"));
                if (environment.acceptsProfiles(Profiles.of("tls"))) {
                    throw new IllegalArgumentException("The render and tls profiles cannot be combined");
                }
            } else {
                DatabaseTarget.parse(url, Set.of("leaktrack_lab3_db", "leaktrack_lab3_test_db",
                        "leaktrack_lab3_test", "leaktrack_lab3_recovery_db"));
            }
        };
    }
}
