package com.example.expensetracker.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI expenseTrackerOpenApi() {
        var problem = new ObjectSchema()
                .addProperty("type", new StringSchema())
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema())
                .addProperty("detail", new StringSchema())
                .addProperty("instance", new StringSchema());
        var components = new Components()
                .addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"))
                .addSchemas("ApiProblem", problem)
                .addResponses("BadRequest", problemResponse(400, "Bad Request", "Request validation failed."))
                .addResponses("NotFound", problemResponse(404, "Not Found", "Resource not found."))
                .addResponses("Conflict", problemResponse(409, "Conflict", "The operation conflicts with an existing record."))
                .addResponses("Unauthorized", new ApiResponse().description("Missing or invalid authentication."));
        return new OpenAPI().info(new Info().title("Expense Tracker API").version("1.0")
                        .description("Personal expenses and monthly budgets in USD. Obtain a JWT using login to access protected operations."))
                .components(components);
    }

    private static ApiResponse problemResponse(int status, String title, String detail) {
        return new ApiResponse().description(detail)
                .content(new Content().addMediaType("application/problem+json", new MediaType()
                        .schema(new Schema<>().$ref("#/components/schemas/ApiProblem"))
                        .example(Map.of("type", "about:blank", "title", title, "status", status, "detail", detail))));
    }
}
