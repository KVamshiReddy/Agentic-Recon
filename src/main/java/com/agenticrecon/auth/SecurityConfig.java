package com.agenticrecon.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * Who may call what.
 *
 * <ul>
 *   <li><b>People</b> sign in with a username and password at
 *       {@code POST /api/auth/login}. The session lives in an HttpOnly cookie,
 *       the person is read again on every call (see {@link CurrentUserFilter}),
 *       and every POST, PUT and DELETE must carry the CSRF token: the UI copies
 *       the {@code XSRF-TOKEN} cookie into an {@code X-XSRF-TOKEN} header.</li>
 *   <li><b>Agents and other programs</b> send {@code Authorization: Bearer ark_...}
 *       with an API key (see {@link ApiKeyAuthenticationFilter}). No session and
 *       no CSRF token: a browser never attaches that header by itself.</li>
 * </ul>
 *
 * Roles (see {@link Role}): ADMIN includes OPERATOR, which includes AGENT.
 * Every rule below names the lowest role allowed.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ApiKeyService apiKeyService,
                                                   AppUserDetailsService userDetailsService,
                                                   CsrfTokenRepository csrfTokenRepository,
                                                   SecurityContextRepository securityContextRepository,
                                                   ObjectMapper objectMapper) throws Exception {
        http.csrf(csrf -> csrf
                .csrfTokenRepository(csrfTokenRepository)
                .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                // Programs authenticate with a header a browser cannot be tricked into sending.
                .ignoringRequestMatchers(request -> request.getHeader("Authorization") != null)
                // The H2 console (h2 profile only) has its own login and forms.
                .ignoringRequestMatchers(request -> request.getRequestURI().startsWith("/h2-console")));

        http.headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        http.securityContext(context -> context.securityContextRepository(securityContextRepository));

        // JSON API: no login page, no browser password pop-up, no redirects.
        http.formLogin(AbstractHttpConfigurer::disable);
        http.httpBasic(AbstractHttpConfigurer::disable);
        http.logout(AbstractHttpConfigurer::disable);
        http.requestCache(cache -> cache.requestCache(new NullRequestCache()));
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, e) ->
                        writeProblem(response, objectMapper, HttpStatus.UNAUTHORIZED, "Sign in to continue."))
                .accessDeniedHandler((request, response, e) ->
                        writeProblem(response, objectMapper, HttpStatus.FORBIDDEN,
                                "Your role does not allow this action.")));

        http.addFilterBefore(new ApiKeyAuthenticationFilter(apiKeyService, objectMapper),
                BasicAuthenticationFilter.class);
        http.addFilterBefore(new CurrentUserFilter(userDetailsService), ApiKeyAuthenticationFilter.class);

        http.authorizeHttpRequests(auth -> auth
                // Signing in, choosing a first password, and the API description for people and agents.
                .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/forgot",
                        "/api/auth/invite/*").permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .requestMatchers("/api/auth/**").authenticated()

                // Health and metrics: served only on the management port, which stays
                // inside the network (see MonitoringConfig), for load balancers and scrapers.
                .requestMatchers(EndpointRequest.toAnyEndpoint()).permitAll()

                // Creating companies: the platform admin only.
                .requestMatchers("/api/admin/companies/**").hasAuthority(SignedInUser.PLATFORM_ADMIN)
                // Users and API keys of the admin's own company.
                .requestMatchers("/api/admin/**").hasRole(Role.ADMIN.name())
                .requestMatchers(HttpMethod.PUT, "/api/profile").hasRole(Role.ADMIN.name())

                // What an agent may change: notes, review and escalation. Never close.
                .requestMatchers(HttpMethod.POST, "/api/breaks/*/notes", "/api/breaks/*/review",
                        "/api/breaks/*/escalate").hasRole(Role.AGENT.name())
                .requestMatchers(HttpMethod.GET, "/api/**").hasRole(Role.AGENT.name())

                // Every other API call changes data: people, or keys with the OPERATOR role.
                .requestMatchers("/api/**").hasRole(Role.OPERATOR.name())

                // The web app's pages and files. The app itself sends signed-out people to /login.
                .anyRequest().permitAll());

        return http.build();
    }

    /** ADMIN may do everything OPERATOR may, and OPERATOR everything AGENT may. */
    @Bean
    public static RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.withDefaultRolePrefix()
                .role(Role.ADMIN.name()).implies(Role.OPERATOR.name())
                .role(Role.OPERATOR.name()).implies(Role.AGENT.name())
                .build();
    }

    /** BCrypt, with the algorithm stored in front of each hash so it can be changed later. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AppUserDetailsService userDetailsService,
                                                       PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /** The session holds who is signed in. */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** The XSRF-TOKEN cookie the UI reads (so not HttpOnly). */
    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repository;
    }

    private static void writeProblem(HttpServletResponse response, ObjectMapper objectMapper,
                                     HttpStatus status, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ProblemDetail.forStatusAndDetail(status, detail));
    }

    /**
     * CSRF for a single-page app, as recommended in the Spring Security reference.
     * The UI sends the raw token from the cookie in a header; server-rendered
     * forms (none here) would send the masked one. Loading the token on every
     * request makes sure the cookie is always set.
     */
    static final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

        private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
        private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

        @Override
        public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
            xor.handle(request, response, csrfToken);
            csrfToken.get();
        }

        @Override
        public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
            String headerValue = request.getHeader(csrfToken.getHeaderName());
            if (StringUtils.hasText(headerValue)) {
                return plain.resolveCsrfTokenValue(request, csrfToken);
            }
            return xor.resolveCsrfTokenValue(request, csrfToken);
        }

    }

}
