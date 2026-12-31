package com.agenticrecon;

import com.agenticrecon.auth.Role;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Signing in, CSRF, roles and API keys. */
@SpringBootTest(properties = "test.database=api-test")
@Import(TestcontainersConfiguration.class)
class AuthApiTest extends ApiTestSupport {

    private static final String PROFILE_BODY = """
            {"name":"Acme","ledgerScale":8,"settlementScale":2,"settlementRounding":"HALF_UP",
             "roundingThreshold":0.005,"criticalThreshold":0.1,"autoResolveEnabled":true}""";

    private static String login(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    private static String note(String text) {
        return "{\"note\":\"" + text + "\"}";
    }

    /** Creates an API key as alice (ADMIN) and returns the whole create response. */
    private String createKey(String name, String role) throws Exception {
        return json(mvc.perform(post("/api/admin/api-keys").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"role\":\"" + role + "\"}"))
                .andExpect(status().isCreated()));
    }

    @Test
    void signedOutCallsAreRefused() throws Exception {
        anonymous.perform(get("/api/overview"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Sign in to continue."));
        anonymous.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        // The web app's pages and the API description stay reachable.
        anonymous.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void signInUsesTheCsrfCookieThenSignOutEndsTheSession() throws Exception {
        // The first call hands out the XSRF-TOKEN cookie the web app copies into a header.
        MvcResult first = anonymous.perform(get("/api/auth/me")).andExpect(status().isUnauthorized()).andReturn();
        Cookie csrfCookie = first.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrfCookie).isNotNull();

        anonymous.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(login(ADMIN, PASSWORD)))
                .andExpect(status().isForbidden());

        anonymous.perform(post("/api/auth/login").cookie(csrfCookie).header("X-XSRF-TOKEN", csrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content(login(ADMIN, "not-the-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Wrong username or password"));

        MvcResult signedIn = anonymous.perform(post("/api/auth/login").cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content(login(" Alice ", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(ADMIN))
                .andExpect(jsonPath("$.company.code").value(COMPANY))
                .andExpect(jsonPath("$.roles[0]").value("ADMIN"))
                .andExpect(jsonPath("$.apiKey").value(false))
                .andReturn();
        MockHttpSession session = (MockHttpSession) signedIn.getRequest().getSession(false);
        Cookie newCsrf = signedIn.getResponse().getCookie("XSRF-TOKEN");
        assertThat(session).isNotNull();
        assertThat(newCsrf).isNotNull();
        assertThat(newCsrf.getValue()).isNotEqualTo(csrfCookie.getValue());

        anonymous.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(ADMIN));

        // A change without the CSRF header is refused, even when signed in.
        anonymous.perform(post("/api/trades/simulate?count=1&tradeDate=2026-09-01").session(session))
                .andExpect(status().isForbidden());

        anonymous.perform(post("/api/auth/logout").session(session).cookie(newCsrf)
                        .header("X-XSRF-TOKEN", newCsrf.getValue()))
                .andExpect(status().isNoContent());
        anonymous.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void agentKeyCanReadAddNotesReviewAndEscalateButNeverClose() throws Exception {
        String date = "2026-09-02";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");
        String runId = runReconciliation(date);
        String breakId = JsonPath.read(json(mvc.perform(get("/api/breaks?runId=" + runId + "&category=CRITICAL"))),
                "$.content[0].breakId");
        String bearer = "Bearer " + JsonPath.read(createKey("triage-agent", "AGENT"), "$.key");

        anonymous.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("apikey:triage-agent"))
                .andExpect(jsonPath("$.roles[0]").value("AGENT"))
                .andExpect(jsonPath("$.apiKey").value(true));
        anonymous.perform(get("/api/breaks/" + breakId).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());

        // No CSRF token needed with a key.
        anonymous.perform(post("/api/breaks/" + breakId + "/notes").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(note("Fill booked twice")))
                .andExpect(status().isOk());
        anonymous.perform(post("/api/breaks/" + breakId + "/review").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(note("Looking into it")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
        anonymous.perform(post("/api/breaks/" + breakId + "/escalate").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(note("Needs a person")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ESCALATED"));

        anonymous.perform(post("/api/breaks/" + breakId + "/close").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(note("Done")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Your role does not allow this action."));
        anonymous.perform(post("/api/runs?tradeDate=" + date).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden());
        anonymous.perform(put("/api/profile").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(PROFILE_BODY))
                .andExpect(status().isForbidden());
        anonymous.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/breaks/" + breakId + "/audit"))
                .andExpect(jsonPath("$[*].actor").value(hasItem("apikey:triage-agent")))
                .andExpect(jsonPath("$[*].action").value(hasItem("NOTE")));

        // A person makes the final call.
        mvc.perform(post("/api/breaks/" + breakId + "/close").contentType(MediaType.APPLICATION_JSON)
                        .content(note("Agent was right: duplicate fill reversed")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void operatorKeyWorksUntilRevoked() throws Exception {
        String created = createKey("settlement-feed", "OPERATOR");
        String bearer = "Bearer " + JsonPath.read(created, "$.key");
        Integer id = JsonPath.read(created, "$.apiKey.id");
        assertThat((String) JsonPath.read(created, "$.apiKey.keyPrefix")).startsWith("ark_");

        anonymous.perform(post("/api/trades/simulate?count=1&tradeDate=2026-09-03")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());

        mvc.perform(post("/api/admin/api-keys/" + id + "/revoke"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        anonymous.perform(get("/api/overview").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isUnauthorized());
        anonymous.perform(get("/api/overview").header(HttpHeaders.AUTHORIZATION, "Bearer ark_wrong"))
                .andExpect(status().isUnauthorized());
        anonymous.perform(get("/api/overview").header(HttpHeaders.AUTHORIZATION, "Basic YWxpY2U6eA=="))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/admin/api-keys").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"settlement-feed\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/admin/api-keys").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"too-powerful\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void operatorWorksButCannotChangeTheProfileOrManagePeople() throws Exception {
        ensureUser(COMPANY, "olga", Role.OPERATOR);
        var olga = mvcAs("olga");

        olga.perform(get("/api/profile")).andExpect(status().isOk());
        olga.perform(post("/api/trades/simulate?count=1&tradeDate=2026-09-04")).andExpect(status().isOk());
        olga.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content(PROFILE_BODY))
                .andExpect(status().isForbidden());
        olga.perform(get("/api/admin/users")).andExpect(status().isForbidden());
        olga.perform(get("/api/admin/api-keys")).andExpect(status().isForbidden());
    }

    @Test
    void adminManagesThePeopleOfTheirCompany() throws Exception {
        mvc.perform(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Pete\",\"displayName\":\"Pete Ross\",\"password\":\"short\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("password must be at least 12 characters"));
        mvc.perform(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Pete\",\"displayName\":\"Pete Ross\",\"password\":\"" + PASSWORD
                                + "\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("pete"));
        mvc.perform(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"pete\",\"displayName\":\"Other\",\"password\":\"" + PASSWORD
                                + "\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isConflict());

        anonymous.perform(post("/api/auth/login").with(validCsrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(login("pete", PASSWORD)))
                .andExpect(status().isOk());

        mvc.perform(put("/api/admin/users/pete").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Pete Ross\",\"role\":\"OPERATOR\",\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        anonymous.perform(post("/api/auth/login").with(validCsrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(login("pete", PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("This account is disabled. Ask an admin of your company."));

        // An admin cannot lock themselves out.
        mvc.perform(put("/api/admin/users/" + ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Alice\",\"role\":\"OPERATOR\",\"enabled\":true}"))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/admin/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].username").value(hasItem("pete")));
    }

    @Test
    void disablingAPersonEndsTheirOpenSession() throws Exception {
        ensureUser(COMPANY, "dora", Role.OPERATOR);
        MockHttpSession session = signIn("dora");
        anonymous.perform(get("/api/overview").session(session)).andExpect(status().isOk());

        updateUser("dora", "OPERATOR", false);

        anonymous.perform(get("/api/overview").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Sign in to continue."));
        // Enabling the account again does not bring the old session back.
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void aRoleChangeAppliesToAnOpenSession() throws Exception {
        ensureUser(COMPANY, "remy", Role.ADMIN);
        MockHttpSession session = signIn("remy");
        anonymous.perform(get("/api/admin/users").session(session)).andExpect(status().isOk());

        updateUser("remy", "OPERATOR", true);

        anonymous.perform(get("/api/admin/users").session(session)).andExpect(status().isForbidden());
        anonymous.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("OPERATOR"));
    }

    @Test
    void aNewPasswordEndsTheOtherSessions() throws Exception {
        ensureUser(COMPANY, "nora", Role.OPERATOR);
        MockHttpSession laptop = signIn("nora");
        MockHttpSession phone = signIn("nora");

        // Changing it themselves: this session goes on, the other one ends.
        anonymous.perform(post("/api/auth/password").session(laptop).with(validCsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"a-brand-new-passphrase\"}"))
                .andExpect(status().isNoContent());
        anonymous.perform(get("/api/overview").session(laptop)).andExpect(status().isOk());
        anonymous.perform(get("/api/overview").session(phone)).andExpect(status().isUnauthorized());

        // An admin sets a new one: every session ends.
        mvc.perform(post("/api/admin/users/nora/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"set-by-an-admin-1\"}"))
                .andExpect(status().is2xxSuccessful());
        anonymous.perform(get("/api/overview").session(laptop)).andExpect(status().isUnauthorized());
    }

    private MockHttpSession signIn(String username) throws Exception {
        return (MockHttpSession) anonymous.perform(post("/api/auth/login").with(validCsrf())
                        .contentType(MediaType.APPLICATION_JSON).content(login(username, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    private void updateUser(String username, String role, boolean enabled) throws Exception {
        mvc.perform(put("/api/admin/users/" + username).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + username + "\",\"role\":\"" + role
                                + "\",\"enabled\":" + enabled + "}"))
                .andExpect(status().isOk());
    }

    @Test
    void peopleChangeTheirOwnPassword() throws Exception {
        ensureUser(COMPANY, "carol", Role.OPERATOR);
        var carol = mvcAs("carol");
        carol.perform(post("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"wrong-password\",\"newPassword\":\"a-brand-new-passphrase\"}"))
                .andExpect(status().isBadRequest());
        carol.perform(post("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"a-brand-new-passphrase\"}"))
                .andExpect(status().isNoContent());
        anonymous.perform(post("/api/auth/login").with(validCsrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(login("carol", "a-brand-new-passphrase")))
                .andExpect(status().isOk());
    }

    @Test
    void onlyThePlatformAdminCreatesCompanies() throws Exception {
        String body = """
                {"code":"zenith","name":"Zenith Crypto","adminUsername":"zed","adminDisplayName":"Zed",
                 "adminPassword":"%s"}""".formatted(PASSWORD);
        mvc.perform(post("/api/admin/companies").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        // "admin" is the platform admin created at first start.
        var platformAdmin = mvcAs("admin");
        platformAdmin.perform(get("/api/auth/me")).andExpect(jsonPath("$.roles[1]").value("PLATFORM_ADMIN"));
        platformAdmin.perform(post("/api/admin/companies").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("ZENITH"));
        platformAdmin.perform(post("/api/admin/companies").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());

        // The new company's admin can sign in and has the default profile.
        mvcAs("zed").perform(get("/api/profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("ZENITH"))
                .andExpect(jsonPath("$.ledgerScale").value(8));
    }

}
