package io.github.zagetsus.events.infrastructure.config;

import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
    private static final String EVENTS = "/api/v1/events";
    private static final String EVENT = EVENTS + "/{eventId}";
    private static final Set<String> ROLES = Set.of("ORGANIZER", "PARTICIPANT", "OPERATOR");

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JsonMapper mapper,
            @Value("${springdoc.api-docs.enabled}") boolean openApi,
            @Value("${scalar.enabled}") boolean scalar)
            throws Exception {
        AuthenticationEntryPoint unauthorized = (_, response, _) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            problem(mapper, response, HttpStatus.UNAUTHORIZED, "A valid bearer token is required.");
        };
        AccessDeniedHandler forbidden =
                (_, response, _) -> problem(mapper, response, HttpStatus.FORBIDDEN, "Access denied.");

        return http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/v1/**"))
                .authorizeHttpRequests(routes -> {
                    routes.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    routes.requestMatchers(GET, "/actuator/health").permitAll();
                    if (openApi) {
                        routes.requestMatchers(GET, "/v3/api-docs", "/v3/api-docs.yaml")
                                .permitAll();
                    }
                    if (scalar) {
                        routes.requestMatchers(GET, "/docs", "/docs/scalar.js").permitAll();
                    }
                    routes.requestMatchers(GET, "/actuator/info", "/actuator/metrics", "/actuator/metrics/{name}")
                            .hasRole("OPERATOR");
                    routes.requestMatchers(POST, EVENTS, EVENT + "/cancel").hasRole("ORGANIZER");
                    routes.requestMatchers(POST, EVENT + "/registrations", EVENT + "/waitlist")
                            .hasRole("PARTICIPANT");
                    routes.requestMatchers(
                                    DELETE, EVENT + "/registrations/{registrationId}", EVENT + "/waitlist/{entryId}")
                            .hasRole("PARTICIPANT");
                    routes.requestMatchers(GET, EVENT).authenticated();
                    routes.anyRequest().denyAll();
                })
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .oauth2ResourceServer(server -> server.authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(authenticationConverter())))
                .build();
    }

    private static JwtAuthenticationConverter authenticationConverter() {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            if (!(jwt.getClaims().get("roles") instanceof List<?> roles)) {
                return List.of();
            }
            return roles.stream()
                    .filter(String.class::isInstance)
                    .filter(ROLES::contains)
                    .distinct()
                    .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                    .toList();
        });
        return converter;
    }

    private static void problem(JsonMapper mapper, HttpServletResponse response, HttpStatus status, String detail)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), ProblemDetail.forStatusAndDetail(status, detail));
    }
}
