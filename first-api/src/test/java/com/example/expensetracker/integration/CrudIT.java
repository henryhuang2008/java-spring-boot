package com.example.expensetracker.integration;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class CrudIT extends AuthenticatedITSupport {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private final MockMvc mvc;
    private final JdbcTemplate jdbc;

    @Autowired
    CrudIT(MockMvc mvc, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.jdbc = jdbc;
    }

    @BeforeEach
    void authenticate() throws Exception {
        signIn(mvc, UUID.randomUUID() + "@example.invalid");
    }

    @Test
    void categoryAndExpenseLifecycle() throws Exception {
        String categoryJson = mvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Food\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Food"))
                .andReturn().getResponse().getContentAsString();
        int categoryId = JsonPath.read(categoryJson, "$.id");

        mvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Food\"}"))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/categories")).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(categoryId));
        mvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest());

        String expenseBody = "{\"amount\":12.40,\"description\":\"Lunch\",\"expenseDate\":\"2020-01-01\",\"categoryId\":" + categoryId + "}";
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON).content(expenseBody.replace("12.40", "-1")))
                .andExpect(status().isBadRequest());
        String expenseJson = mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON).content(expenseBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int expenseId = JsonPath.read(expenseJson, "$.id");
        mvc.perform(get("/api/expenses/{id}", expenseId)).andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(12.4));
        mvc.perform(get("/api/expenses")).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(expenseId));
        mvc.perform(put("/api/expenses/{id}", expenseId).contentType(MediaType.APPLICATION_JSON).content(expenseBody.replace("12.40", "20.00")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(20));
        mvc.perform(delete("/api/categories/{id}", categoryId)).andExpect(status().isConflict());
        mvc.perform(delete("/api/expenses/{id}", expenseId)).andExpect(status().isNoContent());
        mvc.perform(get("/api/expenses/{id}", expenseId)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/categories/{id}", categoryId)).andExpect(status().isNoContent());
        mvc.perform(delete("/api/categories/{id}", categoryId)).andExpect(status().isNotFound());
    }

    @Test
    void otherUsersCategoriesCannotBeSelectedOrDeleted() throws Exception {
        Long ownerId = jdbc.queryForObject("INSERT INTO users(email,password_hash,full_name,created_at) VALUES ('other@example.invalid','!','Other',now()) RETURNING id", Long.class);
        Long categoryId = jdbc.queryForObject("INSERT INTO categories(name,user_id) VALUES ('Other category',?) RETURNING id", Long.class, ownerId);
        mvc.perform(delete("/api/categories/{id}", categoryId)).andExpect(status().isNotFound());
        mvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON).content(
                "{\"amount\":1.00,\"description\":\"Lunch\",\"expenseDate\":\"2020-01-01\",\"categoryId\":" + categoryId + "}"))
                .andExpect(status().isNotFound());
    }
}
