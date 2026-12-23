package com.example.expensetracker.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles(value = "production", inheritProfiles = false)
@Testcontainers
class ProductionOperationsIT extends AuthenticatedITSupport {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private final MockMvc mvc;

    @Autowired
    ProductionOperationsIT(MockMvc mvc) { this.mvc = mvc; }

    @Test
    void productionDisablesApiDocsAndExposesOnlyMinimalHealth() throws Exception {
        var user = registerAndLogin(mvc, "production@example.invalid");
        for (String path : new String[]{"/", "/v3/api-docs", "/swagger-ui/index.html", "/actuator/env"}) {
            mvc.perform(MockMvcRequestBuilders.get(path)).andExpect(status().isUnauthorized());
            mvc.perform(MockMvcRequestBuilders.get(path).header("Authorization", "Bearer " + user.accessToken()))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(MockMvcRequestBuilders.get("/actuator/health/readiness"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }
}
