package com.volnet.backend.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.*;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI contract() {
        return new OpenAPI()
                .info(new Info().title("VOLNET").version("v1"))
                .addServersItem(new io.swagger.v3.oas.models.servers.Server().url("/"))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        "bearer",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT")));
    }

    @Bean
    OpenApiCustomizer secureOperations() {
        return api ->
                api.getPaths()
                        .forEach(
                                (path, item) -> {
                                    if (path.startsWith("/api/v1/")
                                            && !path.startsWith("/api/v1/public/")
                                            && !path.matches(
                                                    "/api/v1/auth/(register|login|refresh|forgot-password|reset-password)"))
                                        item.readOperations()
                                                .forEach(
                                                        op ->
                                                                op.addSecurityItem(
                                                                        new SecurityRequirement()
                                                                                .addList(
                                                                                        "bearer")));
                                });
    }
}
