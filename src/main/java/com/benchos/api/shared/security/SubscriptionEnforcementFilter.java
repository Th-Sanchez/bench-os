package com.benchos.api.shared.security;

import com.benchos.api.shared.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Enforces soft read-only mode for tenants whose trial/subscription has expired.
 * Read endpoints (GET/HEAD/OPTIONS), authentication, billing, public tracking and push token
 * management remain accessible so workshops never lose access to historical data and can reactivate.
 */
public class SubscriptionEnforcementFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final SubscriptionWriteGuard writeGuard;
    private final ObjectMapper objectMapper;

    public SubscriptionEnforcementFilter(SubscriptionWriteGuard writeGuard, ObjectMapper objectMapper) {
        this.writeGuard = writeGuard;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!WRITE_METHODS.contains(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        UUID tenantId = TenantContext.getCurrentTenant().orElse(null);
        if (tenantId == null || isAlwaysAllowedPath(request.getRequestURI())) {
            filterChain.doFilter(request, response);
            return;
        }

        Optional<SubscriptionWriteGuard.WriteBlock> block = writeGuard.checkWriteAccess(tenantId);
        if (block.isPresent()) {
            writePaymentRequired(response, block.get());
            return;
        }

        filterChain.doFilter(request, response);
    }

    private static boolean isAlwaysAllowedPath(String uri) {
        if (uri == null) {
            return true;
        }
        return uri.startsWith("/api/v1/auth/")
                || uri.startsWith("/api/v1/public/")
                || uri.startsWith("/api/v1/billing/")
                || uri.equals("/api/v1/billing")
                || uri.startsWith("/api/v1/webhooks/")
                || uri.startsWith("/api/v1/users/me/push-tokens")
                || uri.startsWith("/track/");
    }

    private void writePaymentRequired(
            HttpServletResponse response,
            SubscriptionWriteGuard.WriteBlock block
    ) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.PAYMENT_REQUIRED, block.detail());
        problem.setTitle("Payment Required");
        problem.setType(URI.create("https://benchos.com/errors/payment-required"));
        problem.setProperty("code", block.code());
        problem.setProperty("timestamp", Instant.now());
        String requestId = MDC.get("requestId");
        if (requestId != null && !requestId.isBlank()) {
            problem.setProperty("requestId", requestId);
        }

        response.setStatus(HttpStatus.PAYMENT_REQUIRED.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
