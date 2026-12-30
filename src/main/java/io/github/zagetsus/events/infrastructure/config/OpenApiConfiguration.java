package io.github.zagetsus.events.infrastructure.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    @Bean
    public OpenAPI javaEventsPlatformOpenAPI() {
        return new OpenAPI()
                .info(new Info().title("Java Events Platform").version("v1").description("""
                                Event management platform focused on registrations,
                                waitlist management, capacity consistency, transactional
                                workflows and event-driven architecture.

                                Developed by THE WOLF.
                                """));
    }
}
