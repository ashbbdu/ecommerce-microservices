package com.commerce.catalog.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    private static final String SECURITY_SCHEME_NAME = "bearerAuth";
    @Bean
    public OpenAPI identityOpenAPI() {
        return new OpenAPI()
                .info(apiInfo())
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME,
                                new SecurityScheme()
                                        .name(SECURITY_SCHEME_NAME)
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("JWT Bearer token obtained from /api/v1/auth/login")
                        )
                );
    }
//  - Info — top-level API description
//  - Contact — who to reach for questions
//  - License — legal/usage terms
    private Info apiInfo() {
        return new Info()
                .title("Product Service API")
                .version("v1")
                .description("Product Creation, Get Product, Product management")
                .contact(new Contact()
                        .name("Ashish Srivastava")
                        .email("cargostario@gmail.com")
                )
                .license(new License().name("Internal").url("https://internal.example.com"));
    }
}
