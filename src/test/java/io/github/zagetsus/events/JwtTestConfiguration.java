package io.github.zagetsus.events;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

@TestConfiguration(proxyBeanMethods = false)
public class JwtTestConfiguration {
    private static final String ISSUER = "https://issuer.example.test";
    private static final String KEYS = ISSUER + "/jwks";

    @Bean
    DynamicPropertyRegistrar jwtTestProperties() {
        return registry -> {
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
            registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> KEYS);
        };
    }

    @Bean
    Tokens tokens(RestTemplate issuerKeyClient) throws JOSEException {
        var key = new RSAKeyGenerator(2048).keyID("test").generate();
        var server = MockRestServiceServer.bindTo(issuerKeyClient).build();
        server.expect(ExpectedCount.manyTimes(), requestTo(KEYS))
                .andRespond(withSuccess(new JWKSet(key.toPublicJWK()).toString(), MediaType.APPLICATION_JSON));
        return new Tokens(key);
    }

    public record Tokens(RSAKey key) {
        public String bearer(UUID subject, String role) throws JOSEException {
            return sign(claims(subject).claim("roles", List.of(role)));
        }

        public JWTClaimsSet.Builder claims(UUID subject) {
            return new JWTClaimsSet.Builder()
                    .issuer(ISSUER)
                    .claim("token_use", "access")
                    .audience("java-events-platform")
                    .subject(subject.toString())
                    .expirationTime(Date.from(Instant.now().plusSeconds(600)));
        }

        public String sign(JWTClaimsSet.Builder claims) throws JOSEException {
            var header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .keyID(key.getKeyID())
                    .build();
            var jwt = new SignedJWT(header, claims.build());
            jwt.sign(new RSASSASigner(key));
            return "Bearer " + jwt.serialize();
        }
    }
}
