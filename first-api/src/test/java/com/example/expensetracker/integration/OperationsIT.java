package com.example.expensetracker.integration;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class OperationsIT extends AuthenticatedITSupport {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private final MockMvc mvc;

    @Autowired
    OperationsIT(MockMvc mvc) { this.mvc = mvc; }

    @Test
    void openApiDocumentsEveryOperationAndSwaggerUiIsAvailable() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        String specification = mvc.perform(MockMvcRequestBuilders.get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.schemas.ExpenseRequest.example.amount").value(12.4))
                .andExpect(jsonPath("$.components.schemas.ExpenseResponse.example.id").value(42))
                .andReturn().getResponse().getContentAsString();
        Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(specification, "$.paths");
        assertFalse(paths.containsKey("/"));
        var expected = Map.of(
                "/api/auth/register", List.of("post"),
                "/api/auth/login", List.of("post"),
                "/api/categories", List.of("get", "post"),
                "/api/categories/{id}", List.of("delete"),
                "/api/expenses", List.of("get", "post"),
                "/api/expenses/{id}", List.of("get", "put", "delete"),
                "/api/budgets/{month}/{categoryId}", List.of("put"),
                "/api/budgets/summary", List.of("get"));
        expected.forEach((path, methods) -> {
            assertNotNull(paths.get(path), path);
            for (String method : methods) {
                Map<String, Object> operation = paths.get(path).get(method);
                assertNotNull(operation, method + " " + path);
                assertNotNull(operation.get("responses"));
                if (path.startsWith("/api/auth/")) {
                    assertTrue(operation.get("security") == null || operation.get("security").equals(List.of()));
                } else {
                    assertEquals(List.of(Map.of("bearerAuth", List.of())), operation.get("security"));
                    assertTrue(((Map<?, ?>) operation.get("responses")).containsKey("401"));
                }
            }
        });
        mvc.perform(MockMvcRequestBuilders.get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void healthEndpointsAndCorrelationLogsWorkWithoutExposingCredentials(CapturedOutput output) throws Exception {
        TestUser user = registerAndLogin(mvc, "operations@example.invalid");
        for (String path : List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")) {
            mvc.perform(MockMvcRequestBuilders.get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist());
        }
        mvc.perform(MockMvcRequestBuilders.get("/actuator/env")).andExpect(status().isUnauthorized());
        String requestId = mvc.perform(MockMvcRequestBuilders.get("/api/categories")
                        .header("Authorization", "Bearer " + user.accessToken()))
                .andExpect(status().isOk()).andExpect(header().exists("X-Request-Id"))
                .andReturn().getResponse().getHeader("X-Request-Id");
        assertTrue(output.getAll().contains(requestId));
        assertTrue(output.getAll().contains("HTTP request completed"));
        assertTrue(output.getAll().contains("durationMs"));
        assertFalse(output.getAll().contains(user.accessToken()));
        mvc.perform(MockMvcRequestBuilders.get("/api/categories")).andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Request-Id"));
    }
}
