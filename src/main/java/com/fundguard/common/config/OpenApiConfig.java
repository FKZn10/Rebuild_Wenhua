package com.fundguard.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    public OpenAPI fundGuardApi(@Value("${fundguard.openapi.title}") String title,
                                @Value("${fundguard.openapi.description}") String description) {
        var jwt = new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT");
        return new OpenAPI().info(new Info().title(title).description(description).version("v1"))
                .components(new Components().addSecuritySchemes("bearerAuth", jwt))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
