package edu.vishvaya.portal.security;

import edu.vishvaya.portal.persistence.AccountRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Set;

public class SessionAccountFilter extends OncePerRequestFilter {
    private static final Set<String> PASSWORD_CHANGE_PATHS = Set.of(
            "/api/auth/me", "/api/auth/csrf", "/api/auth/password", "/api/auth/logout");
    private final AccountRepository accounts;
    public SessionAccountFilter(AccountRepository accounts) { this.accounts = accounts; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
            var current = accounts.byId(principal.id());
            if (current.isEmpty() || !current.get().enabled()
                    || current.get().securityVersion() != principal.version()) {
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
                response.sendError(401);
                return;
            }
            String path = request.getRequestURI().substring(request.getContextPath().length());
            if (principal.passwordChangeRequired() && path.startsWith("/api/")
                    && !path.startsWith("/api/public/") && !PASSWORD_CHANGE_PATHS.contains(path)) {
                response.sendError(403);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
