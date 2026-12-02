package ua.nure.leaktrack.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import ua.nure.leaktrack.exception.ProblemResponses;
import ua.nure.leaktrack.persistence.repository.UserRepository;

final class ActiveAccountFilter extends OncePerRequestFilter {
    private final UserRepository users;
    private final ProblemResponses problems;
    ActiveAccountFilter(UserRepository users, ProblemResponses problems) { this.users = users;
        this.problems = problems; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            ua.nure.leaktrack.persistence.entity.User user = null;
            try { user = users.findById(UUID.fromString(authentication.getName())).orElse(null); }
            catch (IllegalArgumentException ignored) { }
            catch (org.springframework.dao.DataAccessException unavailable) {
                problems.write(request, response, HttpStatus.SERVICE_UNAVAILABLE, "DATABASE_UNAVAILABLE");
                return;
            }
            if (user == null || !"ACTIVE".equals(user.getUserStatus())) {
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
                problems.write(request, response, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED");
                return;
            }
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    user.getUserId().toString(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getUserRole()))));
        }
        chain.doFilter(request, response);
    }
}