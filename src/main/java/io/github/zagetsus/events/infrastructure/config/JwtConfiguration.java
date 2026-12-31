package io.github.zagetsus.events.infrastructure.config;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestTemplate;

@Configuration(proxyBeanMethods = false)
public class JwtConfiguration {
    private static final Pattern SUBJECT =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    @Bean
    RestTemplate issuerKeyClient() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return new RestTemplate(factory);
    }

    @Bean
    JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String keys,
            RestTemplate issuerKeyClient) {
        requireHttps(issuer);
        requireHttps(keys);
        var decoder = NimbusJwtDecoder.withJwkSetUri(keys)
                .restOperations(issuerKeyClient)
                .build();
        var defaults = MappedJwtClaimSetConverter.withDefaults(Map.of());
        decoder.setClaimSetConverter(claims -> {
            var converted = defaults.convert(claims);
            // Spring infers iat from exp minus one second. Validate issuance only when supplied by the issuer.
            if (!claims.containsKey(JwtClaimNames.IAT)) {
                converted.remove(JwtClaimNames.IAT);
            }
            return converted;
        });
        var timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setAllowEmptyExpiryClaim(false);
        var issuedAt = new JwtClaimValidator<Instant>(JwtClaimNames.IAT, iat -> !iat.isAfter(Instant.now()));
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
                new JwtIssuerValidator(issuer),
                new JwtAudienceValidator("java-events-platform"),
                new JwtClaimValidator<Object>("token_use", "access"::equals),
                timestamps,
                jwt -> jwt.hasClaim(JwtClaimNames.IAT) ? issuedAt.validate(jwt) : OAuth2TokenValidatorResult.success(),
                new JwtClaimValidator<String>(
                        JwtClaimNames.SUB,
                        sub -> sub != null && SUBJECT.matcher(sub).matches())));
        return decoder;
    }

    private static void requireHttps(String value) {
        var uri = URI.create(value);
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getFragment() != null) {
            throw new IllegalArgumentException("JWT issuer and JWK set must use trusted HTTPS URLs");
        }
    }
}
