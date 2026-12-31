package com.agenticrecon.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Reads the signed-in person again on every API call. The session only knows
 * who they were at sign-in: this way a new role applies at once, and disabling
 * an account or changing its password ends its open sessions.
 *
 * Created by SecurityConfig, not as a Spring bean, for the same reason as
 * {@link ApiKeyAuthenticationFilter}. It runs before that filter, so it only
 * ever sees people: a key is already checked on every call.
 */
@RequiredArgsConstructor
public class CurrentUserFilter extends OncePerRequestFilter {

    private final AppUserDetailsService userDetailsService;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof SignedInUser person) {
            SignedInUser current = load(person.getUsername());
            if (current == null || !current.isEnabled() || !current.samePasswordAs(person)) {
                endSession(request);
            } else {
                // A new context for this request only: the session itself is not changed.
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        current, null, current.getAuthorities()));
                SecurityContextHolder.setContext(context);
            }
        }
        chain.doFilter(request, response);
    }

    private SignedInUser load(String username) {
        try {
            SignedInUser user = (SignedInUser) userDetailsService.loadUserByUsername(username);
            user.eraseCredentials();
            return user;
        } catch (UsernameNotFoundException e) {
            return null;
        }
    }

    private static void endSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

}
