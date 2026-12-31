package com.example.multitenantaop.api;

import java.security.Principal;
import java.util.List;
import com.example.multitenantaop.config.DemoUsersProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class SessionController {
    private final DemoUsersProperties users;

    public SessionController(DemoUsersProperties users) {
        this.users = users;
    }

    @GetMapping
    public SessionResponse currentUser(Principal principal) {
        List<String> tenants = users.accounts().stream()
                .filter(account -> account.username().equals(principal.getName()))
                .findFirst()
                .orElseThrow()
                .tenants();
        return new SessionResponse(principal.getName(), tenants);
    }

    public record SessionResponse(String username, List<String> tenants) {}
}
