package com.agenticrecon;

import com.agenticrecon.auth.AppUserDetailsService;
import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.auth.CompanyService;
import com.agenticrecon.auth.CreateCompanyRequest;
import com.agenticrecon.auth.CreateUserRequest;
import com.agenticrecon.auth.Role;
import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.auth.UserService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared helpers for tests that drive the real HTTP API against a throwaway
 * PostgreSQL (see TestcontainersConfiguration). Test classes share one
 * database per Spring context, so every test uses its own trade date and
 * never depends on another test's data.
 *
 * {@link #mvc} sends every request as {@code alice}, the admin of company ACME,
 * with a valid CSRF token. A test acts as someone else with
 * {@code .with(as(someone))}, or without signing in through {@link #anonymous}.
 */
@AutoConfigureMockMvc
public abstract class ApiTestSupport {

    protected static final String COMPANY = "ACME";
    protected static final String ADMIN = "alice";
    protected static final String PASSWORD = "correct-horse-battery";
    private static final String TEST_CSRF_TOKEN = "test-csrf-token";
    /** No one signed in, and no CSRF token. */
    @Autowired
    protected MockMvc anonymous;

    /** Signed in as {@link #ADMIN} of {@link #COMPANY}. */
    protected MockMvc mvc;

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private CompanyService companyService;
    @Autowired
    private CompanyRepository companyRepository;
    @Autowired
    private UserService userService;
    @Autowired
    private AppUserDetailsService userDetailsService;

    @BeforeEach
    void signInAsCompanyAdmin() {
        ensureCompany(COMPANY, ADMIN);
        mvc = mvcAs(ADMIN);
    }

    /** A MockMvc that sends every request as this person, with a valid CSRF token. */
    protected MockMvc mvcAs(String username) {
        return MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .defaultRequest(get("/").with(as(signedIn(username))))
                .build();
    }

    /** Creates the company with its admin the first time it is asked for. */
    protected void ensureCompany(String code, String adminUsername) {
        if (companyRepository.existsByCode(code)) {
            return;
        }
        companyService.create(new CreateCompanyRequest(code, code + " Inc.", adminUsername,
                adminUsername + " (admin)", null, PASSWORD), "test");
    }

    /** Adds a person to a company the first time they are asked for. */
    protected void ensureUser(String companyCode, String username, Role role) {
        Long companyId = companyRepository.findByCode(companyCode).orElseThrow().getId();
        try {
            userService.get(companyId, username);
        } catch (RuntimeException notThereYet) {
            userService.create(companyId, new CreateUserRequest(username, username, null, PASSWORD, role), "test");
        }
    }

    protected SignedInUser signedIn(String username) {
        return (SignedInUser) userDetailsService.loadUserByUsername(username);
    }

    /** Act as this person, with a valid CSRF token. */
    protected static RequestPostProcessor as(SignedInUser person) {
        return request -> validCsrf().postProcessRequest(user(person).postProcessRequest(request));
    }

    /**
     * The CSRF cookie and the matching header, as the web app sends them.
     *
     * Spring Security's own csrf() test helper is not used: it replaces the
     * application's cookie-based token store for the rest of the test run,
     * which would hide a broken CSRF setup.
     */
    protected static RequestPostProcessor validCsrf() {
        return request -> {
            request.setCookies(new Cookie("XSRF-TOKEN", TEST_CSRF_TOKEN));
            request.addHeader("X-XSRF-TOKEN", TEST_CSRF_TOKEN);
            return request;
        };
    }

    protected ResultActions postTrade(String tradeDate, String fillId, String symbol, String shares) throws Exception {
        BigDecimal price = new BigDecimal("100");
        String body = """
                {"fillId":"%s","userId":"user_1","symbol":"%s","shares":%s,
                 "price":%s,"notional":%s,"tradeDate":"%s"}
                """.formatted(fillId, symbol, shares, price, new BigDecimal(shares).multiply(price), tradeDate);
        return mvc.perform(post("/api/trades").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected void trade(String tradeDate, String symbol, String shares) throws Exception {
        postTrade(tradeDate, "fill_" + symbol + "_" + shares + "_" + tradeDate, symbol, shares)
                .andExpect(status().isCreated());
    }

    /** Generates settlement; {@code faults} is a query string such as "critical=1&phantom=1". */
    protected void generateSettlement(String tradeDate, String faults) throws Exception {
        mvc.perform(post("/api/settlements/generate?tradeDate=" + tradeDate + "&" + faults))
                .andExpect(status().isOk());
    }

    /** Runs reconciliation and returns the run id. */
    protected String runReconciliation(String tradeDate) throws Exception {
        String json = mvc.perform(post("/api/runs?tradeDate=" + tradeDate))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.runId");
    }

    protected String json(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

}
