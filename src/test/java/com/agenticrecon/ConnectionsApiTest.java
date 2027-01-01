package com.agenticrecon;

import com.agenticrecon.auth.Role;
import com.agenticrecon.breaks.Break;
import com.agenticrecon.monitoring.OperationsAlert;
import com.agenticrecon.monitoring.SlackAlertNotifier;
import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.triage.BreakTriager;
import com.agenticrecon.triage.TriageFinding;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Each company's own Slack channel and AI switch. A small local server stands in for Slack. */
@SpringBootTest(properties = {"test.database=connections",
        "app.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})
@Import({TestcontainersConfiguration.class, ConnectionsApiTest.FakeAi.class})
class ConnectionsApiTest extends ApiTestSupport {

    private static final String PAGE = "/api/admin/connections";
    /** What Slack received, as "path text". */
    private static final List<String> RECEIVED = Collections.synchronizedList(new ArrayList<>());
    private static HttpServer slack;
    private static int answer = 200;

    @TestConfiguration
    static class FakeAi {

        @Bean
        @Primary
        BreakTriager switchedOnTriager() {
            return new BreakTriager() {
                @Override
                public boolean enabled() {
                    return true;
                }

                @Override
                public TriageFinding investigate(Break b, ReconciliationProfile profile) {
                    return new TriageFinding(TriageFinding.Cause.UNKNOWN, "cause", "evidence", "Look.", false,
                            TriageFinding.Confidence.LOW);
                }
            };
        }

    }

    @Autowired
    private SlackAlertNotifier notifier;
    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void slackServer(DynamicPropertyRegistry registry) throws Exception {
        slack = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        slack.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            RECEIVED.add(exchange.getRequestURI().getPath() + " " + JsonPath.read(body, "$.text"));
            exchange.sendResponseHeaders(answer, -1);
            exchange.close();
        });
        slack.start();
        registry.add("app.slack.base-url", ConnectionsApiTest::slackUrl);
    }

    private static String slackUrl() {
        return "http://localhost:" + slack.getAddress().getPort();
    }

    @AfterAll
    static void stopSlack() {
        slack.stop(0);
    }

    @BeforeEach
    void slackAnswersAgain() {
        answer = 200;
        RECEIVED.clear();
    }

    @Test
    void anAdminConnectsSlackAndTheAddressIsNeverShownAgain() throws Exception {
        ensureCompany("SLACKA", "sla");
        MockMvc sla = mvcAs("sla");
        sla.perform(get(PAGE)).andExpect(status().isOk()).andExpect(jsonPath("$.slackConnected").value(false));

        connect(sla, "/services/T1/B1/hush").andExpect(status().isOk())
                .andExpect(jsonPath("$.slackConnected").value(true))
                .andExpect(jsonPath("$.slackSetBy").value("sla"))
                .andExpect(content().string(not(containsString("hush"))));

        // Slack got a hello first, so a wrong address can't be saved.
        assertThat(RECEIVED).hasSize(1);
        assertThat(RECEIVED.get(0)).startsWith("/services/T1/B1/hush ").contains("SLACKA Inc.");

        // Nowhere in the database in readable form, the audit trail included.
        sla.perform(get(PAGE)).andExpect(content().string(not(containsString("hush"))));
        assertThat(jdbc.queryForObject("select slack_webhook from company_connections c join companies o"
                + " on o.id = c.company_id where o.code = 'SLACKA'", String.class)).doesNotContain("hush");
        assertThat(jdbc.queryForList("select detail from audit_log where entity_type = 'CONNECTION'", String.class))
                .isNotEmpty().noneMatch(detail -> detail.contains("hush"));

        sla.perform(post(PAGE + "/slack/test")).andExpect(status().isOk());
        assertThat(RECEIVED).hasSize(2);

        sla.perform(delete(PAGE + "/slack")).andExpect(status().isOk())
                .andExpect(jsonPath("$.slackConnected").value(false));
        sla.perform(post(PAGE + "/slack/test")).andExpect(status().isConflict());
    }

    @Test
    void onlyAWorkingSlackAddressIsSaved() throws Exception {
        ensureCompany("SLACKB", "slb");
        MockMvc slb = mvcAs("slb");
        for (String address : List.of("http://169.254.169.254/latest", slackUrl() + ".evil.example/services/T/B/x",
                slackUrl() + "@evil.example/services/T/B/x", slackUrl() + "/other", slackUrl() + "/services/../x")) {
            connectTo(slb, address).andExpect(status().isBadRequest())
                    .andExpect(content().string(not(containsString("evil.example"))));
        }
        assertThat(RECEIVED).isEmpty();

        answer = 404;
        connect(slb, "/services/T2/B2/gone").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Slack answered 404")));
        slb.perform(get(PAGE)).andExpect(jsonPath("$.slackConnected").value(false));
    }

    @Test
    void alertsGoToTheirOwnCompanysChannelOnly() throws Exception {
        ensureCompany("SLACKC", "slc");
        ensureCompany("SLACKD", "sld");
        connect(mvcAs("slc"), "/services/T3/B3/cc").andExpect(status().isOk());
        RECEIVED.clear();

        notifier.send(alert("SLACKD"));
        assertThat(RECEIVED).isEmpty();

        notifier.send(alert("SLACKC"));
        assertThat(RECEIVED).hasSize(1);
        assertThat(RECEIVED.get(0)).startsWith("/services/T3/B3/cc ");
    }

    @Test
    void aFailedAlertShowsOnThePageUntilOneGetsThrough() throws Exception {
        ensureCompany("SLACKE", "sle");
        MockMvc sle = mvcAs("sle");
        connect(sle, "/services/T4/B4/ee").andExpect(status().isOk());

        answer = 500;
        assertThatThrownBy(() -> notifier.send(alert("SLACKE"))).hasMessageContaining("500");
        sle.perform(get(PAGE)).andExpect(jsonPath("$.slackProblem").value(containsString("500")));

        answer = 200;
        notifier.send(alert("SLACKE"));
        sle.perform(get(PAGE)).andExpect(jsonPath("$.slackProblem").isEmpty());
    }

    @Test
    void eachCompanySwitchesAiForItself() throws Exception {
        ensureCompany("AIOFF", "aia");
        MockMvc aia = mvcAs("aia");
        aia.perform(get("/api/settings")).andExpect(jsonPath("$.aiEnabled").value(true))
                .andExpect(jsonPath("$.aiProblem").isEmpty());

        aia.perform(put(PAGE + "/ai").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.aiAllowed").value(false));

        aia.perform(get("/api/settings")).andExpect(jsonPath("$.aiEnabled").value(false))
                .andExpect(jsonPath("$.aiProblem").value(containsString("switched off for your company")));
        aia.perform(post("/api/breaks/triage?tradeDate=2026-09-14")).andExpect(status().isConflict());
        mvc.perform(get("/api/settings")).andExpect(jsonPath("$.aiEnabled").value(true));
    }

    @Test
    void onlyAdminsSeeThisAndOnlyThePlatformAdminSeesTheServer() throws Exception {
        ensureUser(COMPANY, "opal", Role.OPERATOR);
        mvcAs("opal").perform(get(PAGE)).andExpect(status().isForbidden());

        mvc.perform(get(PAGE)).andExpect(jsonPath("$.server").isEmpty());
        mvcAs("admin").perform(get(PAGE))
                .andExpect(jsonPath("$.server.missingForAi").isEmpty())
                .andExpect(jsonPath("$.server.missingForEmail[0]").value("MAIL_HOST"))
                .andExpect(jsonPath("$.server.missingForSlack").isEmpty());
    }

    private ResultActions connect(MockMvc as, String path) throws Exception {
        return connectTo(as, slackUrl() + path);
    }

    private ResultActions connectTo(MockMvc as, String address) throws Exception {
        return as.perform(put(PAGE + "/slack").contentType(MediaType.APPLICATION_JSON)
                .content("{\"webhookUrl\":\"" + address + "\"}"));
    }

    private static OperationsAlert alert(String company) {
        return new OperationsAlert(OperationsAlert.Kind.RUN_FAILED, company, "down", List.of(), null);
    }

}
