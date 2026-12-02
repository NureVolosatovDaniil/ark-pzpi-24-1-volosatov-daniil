package ua.nure.leaktrack.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TimeConfiguration {
    @Bean
    Clock clock() { return Clock.systemUTC(); }
    @Bean
    ZoneId applicationZone(@Value("${leaktrack.time-zone:UTC}") String name) { return ZoneId.of(name); }
}