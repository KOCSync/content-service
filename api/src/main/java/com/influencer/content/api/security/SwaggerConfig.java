package com.influencer.content.api.security;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@SecurityScheme(
        name = "BearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
public class SwaggerConfig {

    private static final String APP_VERSION = "v1.0.0";

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI().info(new Info()
                        .title("Content Service API Documentation")
                        .version(APP_VERSION)
                        .description("Tồn kho sản phẩm mẫu + vận chuyển (FR-09/FR-10, CoreFlows content-service)"))
                .addSecurityItem(new SecurityRequirement().addList("BearerAuth"));
    }
}
