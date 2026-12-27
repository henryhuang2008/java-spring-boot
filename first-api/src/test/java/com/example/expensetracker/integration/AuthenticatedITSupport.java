package com.example.expensetracker.integration;

import com.jayway.jsonpath.JsonPath;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
abstract class AuthenticatedITSupport {
    private static final String SIGNING_SECRET = generateSecret();
    private String accessToken;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("app.jwt.secret", () -> SIGNING_SECRET);
    }

    private static String generateSecret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    protected static record TestUser(long id, String accessToken) {
        @Override
        public String toString() { return "TestUser[id=" + id + ", accessToken=<redacted>]"; }
    }

    protected static TestUser registerAndLogin(MockMvc mvc, String email) throws Exception {
        String password = UUID.randomUUID().toString();
        String registration = mvc.perform(MockMvcRequestBuilders.post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"fullName\":\"Test User\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(registration, "$.id");
        String login = mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new TestUser(id.longValue(), JsonPath.read(login, "$.accessToken"));
    }

    protected long signIn(MockMvc mvc, String email) throws Exception {
        TestUser user = registerAndLogin(mvc, email);
        accessToken = user.accessToken();
        return user.id();
    }

    protected MockHttpServletRequestBuilder get(String path, Object... variables) {
        return authorized(MockMvcRequestBuilders.get(path, variables));
    }

    protected MockHttpServletRequestBuilder post(String path, Object... variables) {
        return authorized(MockMvcRequestBuilders.post(path, variables));
    }

    protected MockHttpServletRequestBuilder put(String path, Object... variables) {
        return authorized(MockMvcRequestBuilders.put(path, variables));
    }

    protected MockHttpServletRequestBuilder delete(String path, Object... variables) {
        return authorized(MockMvcRequestBuilders.delete(path, variables));
    }

    protected MockHttpServletRequestBuilder patch(String path, Object... variables) {
        return authorized(MockMvcRequestBuilders.patch(path, variables));
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder) {
        return builder.header("Authorization", "Bearer " + accessToken);
    }
}
