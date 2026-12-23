package com.example.expensetracker.integration;

import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
class AuthIT extends AuthenticatedITSupport {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    private final MockMvc mvc;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;

    @Autowired
    AuthIT(MockMvc mvc, JdbcTemplate jdbc, PasswordEncoder passwords, JwtEncoder encoder) {
        this.mvc = mvc;
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.encoder = encoder;
    }

    @Test
    void registrationAndLoginValidateAndProtectCredentials(CapturedOutput output) throws Exception {
        String password = UUID.randomUUID().toString();
        String email = "person@example.invalid";
        String registration = """
                {"email":" PERSON@EXAMPLE.INVALID ","password":"%s","fullName":"Person"}
                """.formatted(password);

        MvcResult registered = mvc.perform(MockMvcRequestBuilders.post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(registration))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.password").doesNotExist()).andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist()).andReturn();
        String stored = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);
        assertNotEquals(password, stored);
        assertTrue(stored.startsWith("{argon2id}$argon2id$v=19$m=19456,t=2,p=1$"));
        assertTrue(passwords.matches(password, stored));
        assertFalse(registered.getResponse().getContentAsString().contains(password));

        mvc.perform(MockMvcRequestBuilders.post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(registration))
                .andExpect(status().isConflict());
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"invalid\",\"password\":\"short\",\"fullName\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isArray());
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"oversized@example.invalid\",\"password\":\"" + "a".repeat(257) + "\",\"fullName\":\"Test User\"}"))
                .andExpect(status().isBadRequest());

        String wrong = UUID.randomUUID().toString();
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(email, wrong))).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(loginBody("unknown@example.invalid", wrong))).andExpect(status().isUnauthorized());
        MvcResult login = mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(" PERSON@EXAMPLE.INVALID ", password)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900)).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        MvcResult list = mvc.perform(bearer(MockMvcRequestBuilders.get("/api/categories"), token))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty()).andReturn();
        assertFalse(list.getResponse().getContentAsString().contains(token));
        assertFalse(login.getResponse().getContentAsString().contains(password));
        assertFalse(output.getAll().contains(password));
        assertFalse(output.getAll().contains(token));
        assertFalse(output.getAll().contains(stored));
    }

    @Test
    void argon2idSupportsPasswordsBeyondLegacyBcryptByteLimit() throws Exception {
        String email = "unicode@example.invalid";
        String sharedPrefix = "密".repeat(24);
        String password = sharedPrefix + "correct";
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"fullName\":\"Test User\"}"))
                .andExpect(status().isCreated());
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(email, sharedPrefix + "wrong")))
                .andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(email, password)))
                .andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(email, "a".repeat(257))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void successfulLegacyLoginUpgradesPrefixedAndUnprefixedBcryptHashes() throws Exception {
        var bcrypt = new BCryptPasswordEncoder();
        String password = UUID.randomUUID().toString() + UUID.randomUUID();
        for (boolean prefixed : List.of(false, true)) {
            String email = "legacy-" + prefixed + "@example.invalid";
            String initialHash = (prefixed ? "{bcrypt}" : "") + bcrypt.encode(password);
            Long userId = jdbc.queryForObject(
                    "INSERT INTO users(email,password_hash,full_name,created_at) VALUES (?,?,?,now()) RETURNING id",
                    Long.class, email, initialHash, "Legacy User");

            // An appended suffix must never authenticate a 72-byte legacy password by truncation.
            mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(email, password + "extra")))
                    .andExpect(status().isUnauthorized());
            mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(email, UUID.randomUUID().toString())))
                    .andExpect(status().isUnauthorized());
            assertEquals(initialHash, jdbc.queryForObject(
                    "SELECT password_hash FROM users WHERE id = ?", String.class, userId));

            MvcResult result = mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(email, password)))
                    .andExpect(status().isOk()).andReturn();
            String upgraded = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, userId);
            assertTrue(upgraded.startsWith("{argon2id}$argon2id$"));
            assertTrue(passwords.matches(password, upgraded));
            String token = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
            mvc.perform(bearer(MockMvcRequestBuilders.get("/api/categories"), token)).andExpect(status().isOk());

            mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(email, password)))
                    .andExpect(status().isOk());
            assertEquals(upgraded, jdbc.queryForObject(
                    "SELECT password_hash FROM users WHERE id = ?", String.class, userId));
        }
    }

    @Test
    void missingMalformedExpiredAndTamperedTokensAreRejected() throws Exception {
        TestUser user = registerAndLogin(mvc, "tokens@example.invalid");
        for (MockHttpServletRequestBuilder request : List.of(
                MockMvcRequestBuilders.get("/api/categories"),
                MockMvcRequestBuilders.post("/api/categories"),
                MockMvcRequestBuilders.delete("/api/categories/1"),
                MockMvcRequestBuilders.get("/api/expenses"),
                MockMvcRequestBuilders.get("/api/expenses/1"),
                MockMvcRequestBuilders.post("/api/expenses"),
                MockMvcRequestBuilders.put("/api/expenses/1"),
                MockMvcRequestBuilders.delete("/api/expenses/1"),
                MockMvcRequestBuilders.put("/api/budgets/2025-12/1"),
                MockMvcRequestBuilders.get("/api/budgets/summary").param("month", "2025-12"))) {
            mvc.perform(request).andExpect(status().isUnauthorized());
        }

        String valid = user.accessToken();
        int signatureStart = valid.lastIndexOf('.') + 1;
        String tampered = valid.substring(0, signatureStart)
                + (valid.charAt(signatureStart) == 'A' ? 'B' : 'A') + valid.substring(signatureStart + 1);
        Instant now = Instant.now();
        List<String> invalidTokens = List.of("not-a-jwt", tampered,
                token(user.id(), "expense-tracker", "expense-tracker-api", now.minusSeconds(120)),
                token(user.id(), "wrong-issuer", "expense-tracker-api", now.plusSeconds(60)),
                token(user.id(), "expense-tracker", "wrong-audience", now.plusSeconds(60)),
                token(user.id(), "expense-tracker", "expense-tracker-api", null));
        for (String invalid : invalidTokens) {
            mvc.perform(bearer(MockMvcRequestBuilders.get("/api/categories"), invalid))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/categories"), valid)).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.get("/api/categories")).andExpect(status().isUnauthorized());
    }

    @Test
    void twoAuthenticatedUsersCannotReadWriteOrAggregateEachOthersData() throws Exception {
        TestUser alice = registerAndLogin(mvc, "alice@example.invalid");
        TestUser bob = registerAndLogin(mvc, "bob@example.invalid");
        long aliceCategory = createCategory(alice, "Food");
        long bobCategory = createCategory(bob, "Food");
        long aliceExpense = createExpense(alice, aliceCategory, "12.50");
        long bobExpense = createExpense(bob, bobCategory, "100.00");
        setBudget(alice, aliceCategory, "20.00");
        setBudget(bob, bobCategory, "200.00");

        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/categories"), alice.accessToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(aliceCategory));
        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/expenses"), alice.accessToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(aliceExpense));
        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/expenses").param("categoryId", Long.toString(bobCategory)), alice.accessToken()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/expenses/{id}", bobExpense), alice.accessToken()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(MockMvcRequestBuilders.delete("/api/expenses/{id}", bobExpense), alice.accessToken()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(MockMvcRequestBuilders.put("/api/expenses/{id}", bobExpense), alice.accessToken())
                .contentType(MediaType.APPLICATION_JSON).content(expenseBody(aliceCategory, "2.00"))).andExpect(status().isNotFound());
        mvc.perform(bearer(MockMvcRequestBuilders.put("/api/expenses/{id}", aliceExpense), alice.accessToken())
                .contentType(MediaType.APPLICATION_JSON).content(expenseBody(bobCategory, "2.00"))).andExpect(status().isNotFound());
        mvc.perform(bearer(MockMvcRequestBuilders.post("/api/expenses"), alice.accessToken())
                .contentType(MediaType.APPLICATION_JSON).content(expenseBody(bobCategory, "2.00"))).andExpect(status().isNotFound());
        mvc.perform(bearer(MockMvcRequestBuilders.delete("/api/categories/{id}", bobCategory), alice.accessToken()))
                .andExpect(status().isNotFound());
        mvc.perform(bearer(MockMvcRequestBuilders.put("/api/budgets/2025-12/{id}", bobCategory), alice.accessToken())
                .contentType(MediaType.APPLICATION_JSON).content("{\"limitAmount\":1}")).andExpect(status().isNotFound());

        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/budgets/summary").param("month", "2025-12"), alice.accessToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories.length()").value(1))
                .andExpect(jsonPath("$.categories[0].categoryId").value(aliceCategory))
                .andExpect(jsonPath("$.categories[0].spentAmount").value(12.5))
                .andExpect(jsonPath("$.categories[0].limitAmount").value(20));
        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/budgets/summary").param("month", "2025-12"), bob.accessToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories.length()").value(1))
                .andExpect(jsonPath("$.categories[0].spentAmount").value(100))
                .andExpect(jsonPath("$.categories[0].limitAmount").value(200));
        mvc.perform(bearer(MockMvcRequestBuilders.get("/api/expenses/{id}", bobExpense), bob.accessToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(100));
    }

    private String token(long userId, String issuer, String audience, Instant expiresAt) {
        var claims = JwtClaimsSet.builder().subject(Long.toString(userId)).issuer(issuer).audience(List.of(audience))
                .issuedAt(Instant.now().minusSeconds(300));
        if (expiresAt != null) claims.expiresAt(expiresAt);
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }

    private static String loginBody(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private long createCategory(TestUser user, String name) throws Exception {
        String body = mvc.perform(bearer(MockMvcRequestBuilders.post("/api/categories"), user.accessToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private long createExpense(TestUser user, long category, String amount) throws Exception {
        String body = mvc.perform(bearer(MockMvcRequestBuilders.post("/api/expenses"), user.accessToken())
                        .contentType(MediaType.APPLICATION_JSON).content(expenseBody(category, amount)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void setBudget(TestUser user, long category, String amount) throws Exception {
        mvc.perform(bearer(MockMvcRequestBuilders.put("/api/budgets/2025-12/{id}", category), user.accessToken())
                .contentType(MediaType.APPLICATION_JSON).content("{\"limitAmount\":" + amount + "}"))
                .andExpect(status().isCreated());
    }

    private static String expenseBody(long category, String amount) {
        return "{\"amount\":" + amount + ",\"description\":\"Lunch\",\"expenseDate\":\"2025-12-31\",\"categoryId\":" + category + "}";
    }

    private static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return request.header("Authorization", "Bearer " + token);
    }
}
