package ml.astraschool.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final JdbcSchoolUserDetailsService users;

    public JwtAuthenticationFilter(JwtService jwtService, JdbcSchoolUserDetailsService users) {
        this.jwtService = jwtService;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            String token = header.substring(7);
            try {
                Claims claims = jwtService.parse(token);
                String username = claims.getSubject();
                String tokenUserId = claims.get("uid", String.class);
                if (username == null || tokenUserId == null) {
                    unauthorized(response);
                    return;
                }

                // Recharger le compte à chaque requête : désactivation, verrouillage
                // et révocation de permissions prennent effet sans attendre l'expiration du JWT.
                SchoolUserDetails user = (SchoolUserDetails) users.loadUserByUsername(username);
                if (!user.getId().equals(UUID.fromString(tokenUserId))) {
                    unauthorized(response);
                    return;
                }

                var authentication = new UsernamePasswordAuthenticationToken(
                        user, null, user.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authentication);
                if (user.mustChangePassword()
                        && !("POST".equalsIgnoreCase(request.getMethod())
                        && "/api/auth/change-password".equals(request.getServletPath()))) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN,
                            "Vous devez modifier votre mot de passe avant de continuer.");
                    return;
                }
            } catch (JwtException | IllegalArgumentException | AuthenticationException exception) {
                SecurityContextHolder.clearContext();
                unauthorized(response);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private void unauthorized(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Jeton invalide, expiré ou compte indisponible");
    }
}
