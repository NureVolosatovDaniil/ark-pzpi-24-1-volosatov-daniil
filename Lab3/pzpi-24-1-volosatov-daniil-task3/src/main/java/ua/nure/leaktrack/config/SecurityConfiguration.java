package ua.nure.leaktrack.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import ua.nure.leaktrack.exception.ProblemResponses;
import ua.nure.leaktrack.persistence.repository.UserRepository;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean
    SecurityContextRepository securityContextRepository() { return new HttpSessionSecurityContextRepository(); }
    @Bean
    HttpSessionCsrfTokenRepository csrfTokenRepository() { return new HttpSessionCsrfTokenRepository(); }

    @Bean
    @Order(0)
    SecurityFilterChain deviceSecurity(HttpSecurity http, ProblemResponses problems) throws Exception {
        // This route authenticates a device key on every request and never accepts a cookie as credentials.
        return http.securityMatcher("/api/v1/iot/**")
                .authorizeHttpRequests(rules -> rules.requestMatchers(HttpMethod.POST,"/api/v1/iot/devices/*/readings")
                        .permitAll().anyRequest().denyAll())
                .csrf(AbstractHttpConfigurer::disable)
                .securityContext(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable).formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable).logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request,response,error) ->
                        problems.write(request,response,HttpStatus.UNAUTHORIZED,"AUTHENTICATION_REQUIRED"))
                        .accessDeniedHandler((request,response,error) -> problems.write(request,response,HttpStatus.FORBIDDEN,"ACCESS_DENIED")))
                .build();
    }

    @Bean
    @Order(1)
    SecurityFilterChain apiSecurity(HttpSecurity http, UserRepository users, ProblemResponses problems,
                                   SecurityContextRepository contexts, HttpSessionCsrfTokenRepository csrf) throws Exception {
        return http.securityMatcher("/api/v1/**")
                .authorizeHttpRequests(rules -> rules
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .anyRequest().authenticated())
                .securityContext(context -> context.securityContextRepository(contexts))
                .csrf(config -> config.csrfTokenRepository(csrf))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) ->
                                problems.write(request, response, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED"))
                        .accessDeniedHandler((request, response, error) ->
                                problems.write(request, response, HttpStatus.FORBIDDEN, "ACCESS_DENIED")))
                .addFilterAfter(new ActiveAccountFilter(users, problems), SecurityContextHolderFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain otherSecurity(HttpSecurity http, ProblemResponses problems) throws Exception {
        return http.authorizeHttpRequests(rules -> rules
                        .requestMatchers(HttpMethod.GET, "/health").permitAll().anyRequest().denyAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable).httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) ->
                                problems.write(request, response, HttpStatus.FORBIDDEN, "ACCESS_DENIED"))
                        .accessDeniedHandler((request, response, error) ->
                                problems.write(request, response, HttpStatus.FORBIDDEN, "ACCESS_DENIED")))
                .build();
    }
}