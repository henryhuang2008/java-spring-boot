package com.example.multitenantaop.tenancy;

import java.io.IOException;
import com.example.multitenantaop.api.ProblemWriter;
import com.example.multitenantaop.config.DemoUsersProperties;
import com.example.multitenantaop.config.TenantProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class TenantSelectionFilter extends OncePerRequestFilter {
    private final DemoUsersProperties users;
    private final TenantProperties tenants;

    public TenantSelectionFilter(DemoUsersProperties users, TenantProperties tenants) {
        this.users = users;
        this.tenants = tenants;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/orders")
                && !request.getRequestURI().startsWith("/api/inventory");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            chain.doFilter(request, response);
            return;
        }
        String tenantId = request.getHeader("X-Tenant-Id");
        if (tenantId == null || tenantId.isBlank() || !tenants.databases().containsKey(tenantId)) {
            ProblemWriter.write(response, 400, "Bad Request", "A known X-Tenant-Id is required");
            return;
        }
        boolean allowed = users.accounts().stream()
                .anyMatch(account -> account.username().equals(authentication.getName())
                        && account.tenants().contains(tenantId));
        if (!allowed) {
            ProblemWriter.write(response, 403, "Forbidden", "Tenant access is denied");
            return;
        }
        TenantSelection.set(tenantId);
        try {
            chain.doFilter(request, response);
        } finally {
            TenantSelection.clear();
        }
    }
}
