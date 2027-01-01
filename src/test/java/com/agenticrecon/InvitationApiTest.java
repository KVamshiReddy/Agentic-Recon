package com.agenticrecon;

import com.agenticrecon.auth.AppUser;
import com.agenticrecon.auth.AppUserRepository;
import com.agenticrecon.auth.Role;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetup;
import com.jayway.jsonpath.JsonPath;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.TestSocketUtils;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** New people get an email with a link to choose their password. Sent to a real mail server inside the test. */
@SpringBootTest(properties = {"test.database=invitations", "app.public-url=https://recon.example/"})
@Import(TestcontainersConfiguration.class)
class InvitationApiTest extends ApiTestSupport {

    private static final String LINK_START = "https://recon.example/join#";
    private static final GreenMail MAIL = new GreenMail(new ServerSetup(
            TestSocketUtils.findAvailableTcpPort(), "127.0.0.1", ServerSetup.PROTOCOL_SMTP));

    @Autowired
    private AppUserRepository userRepository;

    @DynamicPropertySource
    static void mailServer(DynamicPropertyRegistry registry) {
        MAIL.start();
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> MAIL.getSmtp().getPort());
        registry.add("spring.mail.properties.mail.smtp.starttls.enable", () -> "false");
        registry.add("spring.mail.properties.mail.smtp.starttls.required", () -> "false");
        registry.add("app.mail.from", () -> "recon@example.com");
    }

    @AfterAll
    static void stopMailServer() {
        MAIL.stop();
    }

    @BeforeEach
    void emptyInbox() throws Exception {
        if (!MAIL.isRunning()) {
            MAIL.start();
        }
        MAIL.purgeEmailFromAllMailboxes();
    }

    @Test
    void aNewCompanysAdminIsEmailedALinkAndChoosesTheirPassword() throws Exception {
        createCompany("NORTH", "nina", "nina@north.example")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("NORTH"))
                .andExpect(jsonPath("$.invite.emailed").value(true))
                .andExpect(jsonPath("$.invite.token").doesNotExist());

        MimeMessage email = onlyEmail();
        assertThat(email.getAllRecipients()[0].toString()).isEqualTo("nina@north.example");
        assertThat(GreenMailUtil.getBody(email)).contains("nina").contains("NORTH Inc.");
        String token = tokenIn(email);

        // The platform admin sees who the company's admin is, and that they haven't joined.
        assertThat(adminStatus("NORTH")).isEqualTo("INVITED");

        // The page shows who the link is for, then takes a password.
        open("check", "{\"token\":\"" + token + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("nina"))
                .andExpect(jsonPath("$.companyName").value("NORTH Inc."));
        accept(token, "short").andExpect(status().isBadRequest());
        accept(token, PASSWORD).andExpect(status().isNoContent());
        signIn("nina").andExpect(status().isOk());
        assertThat(adminStatus("NORTH")).isEqualTo("ACTIVE");

        // The link works once.
        accept(token, "another-long-password").andExpect(status().isBadRequest());
    }

    @Test
    void anAdminInvitesAPersonWhoCannotSignInBeforeThat() throws Exception {
        addPerson("ivan", "ivan@acme.example").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("INVITED"))
                .andExpect(jsonPath("$.invite.emailed").value(true));
        signIn("ivan").andExpect(status().isUnauthorized());

        // Only a hash is stored, never the link.
        AppUser ivan = userRepository.findByUsername("ivan").orElseThrow();
        assertThat(ivan.getInviteHash()).isNotEqualTo(tokenIn(onlyEmail())).hasSize(64);
    }

    @Test
    void aNewLinkReplacesTheOldOne() throws Exception {
        addPerson("lena", "lena@acme.example").andExpect(status().isCreated());
        String first = tokenIn(onlyEmail());
        MAIL.purgeEmailFromAllMailboxes();

        mvc.perform(post("/api/admin/users/lena/invite").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"lena.new@acme.example\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("lena.new@acme.example"));

        accept(first, PASSWORD).andExpect(status().isBadRequest());
        accept(tokenIn(onlyEmail()), PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void anOldLinkStopsWorking() throws Exception {
        addPerson("omar", "omar@acme.example").andExpect(status().isCreated());
        AppUser omar = userRepository.findByUsername("omar").orElseThrow();
        omar.setInviteExpiresAt(omar.getCreatedAt().minusMinutes(1));
        userRepository.save(omar);

        accept(tokenIn(onlyEmail()), PASSWORD).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/users"))
                .andExpect(jsonPath("$[?(@.username=='omar')].status").value("INVITE_EXPIRED"));
    }

    @Test
    void aDisabledPersonsLinkDoesNotWork() throws Exception {
        addPerson("dina", "dina@acme.example").andExpect(status().isCreated());
        mvc.perform(put("/api/admin/users/dina").contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"dina\",\"role\":\"OPERATOR\",\"enabled\":false}"))
                .andExpect(status().isOk());

        accept(tokenIn(onlyEmail()), PASSWORD).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/users/dina/invite").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"dina@acme.example\"}")).andExpect(status().isConflict());
    }

    @Test
    void whenTheEmailCannotBeSentTheLinkIsHandedBack() throws Exception {
        MAIL.stop();
        String response = json(addPerson("fred", "fred@acme.example").andExpect(status().isCreated())
                .andExpect(jsonPath("$.invite.emailed").value(false))
                .andExpect(jsonPath("$.invite.problem").value("The email could not be sent.")));

        accept(JsonPath.read(response, "$.invite.token"), PASSWORD).andExpect(status().isNoContent());
        signIn("fred").andExpect(status().isOk());
    }

    @Test
    void onlyThePlatformAdminSendsLinksToOtherCompanies() throws Exception {
        createCompany("SOUTH", "sam", "sam@south.example").andExpect(status().isCreated());
        MAIL.purgeEmailFromAllMailboxes();
        String path = "/api/admin/companies/SOUTH/admins/sam/invite";
        String body = "{\"email\":\"sam@south.example\"}";

        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/users/sam/invite").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        mvcAs("admin").perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        assertThat(MAIL.getReceivedMessages()).hasSize(1);

        // Only the company's admins: its other people are its own business.
        ensureUser("SOUTH", "sue", Role.OPERATOR);
        mvcAs("admin").perform(post("/api/admin/companies/SOUTH/admins/sue/invite")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
    }

    @Test
    void someoneWhoForgotTheirPasswordAsksForALinkThemselves() throws Exception {
        ensureUser(COMPANY, "fern", Role.OPERATOR);
        // Without an email on the account nothing is sent, and the answer doesn't say so.
        forgot("fern").andExpect(status().isNoContent());
        forgot("nobody-here").andExpect(status().isNoContent());

        mvcAs("fern").perform(put("/api/auth/email").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"fern@acme.example\",\"currentPassword\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        mvcAs("fern").perform(put("/api/auth/email").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"fern@acme.example\",\"currentPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isNoContent());
        mvcAs("fern").perform(get("/api/auth/me")).andExpect(jsonPath("$.email").value("fern@acme.example"));

        forgot("Fern").andExpect(status().isNoContent());
        assertThat(MAIL.waitForIncomingEmail(5000, 1)).isTrue();
        // Asking again at once doesn't fill their inbox.
        forgot("fern").andExpect(status().isNoContent());
        assertThat(MAIL.waitForIncomingEmail(1000, 2)).isFalse();

        // Only those who can read the inbox get in; until then the old password works.
        signIn("fern").andExpect(status().isOk());
        accept(tokenIn(onlyEmail()), "a-different-password").andExpect(status().isNoContent());
        signIn("fern").andExpect(status().isUnauthorized());
    }

    private ResultActions forgot(String username) throws Exception {
        return anonymous.perform(post("/api/auth/forgot").with(validCsrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\"}"));
    }

    @Test
    void aPersonNeedsAnEmailOrAPassword() throws Exception {
        mvc.perform(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"displayName\":\"Nobody\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isBadRequest());
        addPerson("badmail", "not an email").andExpect(status().isBadRequest());
    }

    private ResultActions createCompany(String code, String admin, String email) throws Exception {
        return mvcAs("admin").perform(post("/api/admin/companies").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"%s","name":"%s Inc.","adminUsername":"%s","adminDisplayName":"%s","adminEmail":"%s"}"""
                .formatted(code, code, admin, admin, email)));
    }

    private ResultActions addPerson(String username, String email) throws Exception {
        return mvc.perform(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"%s","displayName":"%s","email":"%s","role":"OPERATOR"}"""
                .formatted(username, username, email)));
    }

    private ResultActions accept(String token, String password) throws Exception {
        return open("accept", "{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}");
    }

    private ResultActions open(String step, String body) throws Exception {
        return anonymous.perform(post("/api/auth/invite/" + step).with(validCsrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions signIn(String username) throws Exception {
        return anonymous.perform(post("/api/auth/login").with(validCsrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"));
    }

    private String adminStatus(String companyCode) throws Exception {
        String companies = json(mvcAs("admin").perform(get("/api/admin/companies")).andExpect(status().isOk()));
        List<String> found = JsonPath.read(companies, "$[?(@.code=='" + companyCode + "')].admins[0].status");
        return found.get(0);
    }

    private static MimeMessage onlyEmail() {
        assertThat(MAIL.getReceivedMessages()).hasSize(1);
        return MAIL.getReceivedMessages()[0];
    }

    private static String tokenIn(MimeMessage email) {
        String body = GreenMailUtil.getBody(email);
        int start = body.indexOf(LINK_START);
        assertThat(start).as("the email has a link").isNotNegative();
        return body.substring(start + LINK_START.length()).split("\\s")[0];
    }

}
