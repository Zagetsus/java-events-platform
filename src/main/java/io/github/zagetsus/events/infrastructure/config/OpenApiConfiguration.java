package io.github.zagetsus.events.infrastructure.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    @Bean
    public OpenAPI javaEventsPlatformOpenAPI() {
        var bearer = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .description("""
                        RS256 access token from the trusted issuer. Requires audience java-events-platform,
                        a UUID subject and expiration. The optional roles array grants operation-specific access.
                        """);
        return new OpenAPI()
                .components(new Components().addSecuritySchemes("bearerAuth", bearer))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .info(new Info().title("Java Events Platform").version("v1").description("""
                                Event management platform focused on registrations,
                                waitlist management, capacity consistency, transactional
                                workflows and event-driven architecture.

                                Send a trusted bearer JWT. Any authenticated user can read event details.
                                ORGANIZER can create and cancel events. PARTICIPANT can register, cancel registrations,
                                join waitlists and withdraw. OPERATOR grants access to metrics and info.
                                Body identities must match the JWT subject. Only the organizer can cancel an event.
                                Participant records outside the caller's event and identity return 404.

                                Developed by THE WOLF.
                                """));
    }

    @Bean
    OpenApiCustomizer securityResponses() {
        return api -> api.getPaths()
                .values()
                .forEach(path -> path.readOperations().forEach(operation -> {
                    operation.getResponses().addApiResponse("401", problem("Missing or invalid bearer token"));
                    operation.getResponses().addApiResponse("403", problem("Insufficient role or ownership"));
                }));
    }

    private static ApiResponse problem(String description) {
        var schema = new Schema<>().$ref("#/components/schemas/ProblemDetail");
        return new ApiResponse()
                .description(description)
                .content(new Content().addMediaType("application/problem+json", new MediaType().schema(schema)));
    }
}
