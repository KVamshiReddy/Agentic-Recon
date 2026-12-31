package com.agenticrecon.monitoring;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What is posted to Slack and when, against a small local server standing in for Slack. */
class SlackAlertNotifierTest {

    private static final String SECRET = "secret-part";

    private final List<String> received = new ArrayList<>();
    private HttpServer slack;
    private String webhook;
    private int answer = 200;

    @BeforeEach
    void startSlack() throws Exception {
        slack = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        slack.createContext("/", exchange -> {
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(answer, -1);
            exchange.close();
        });
        slack.start();
        webhook = "http://localhost:" + slack.getAddress().getPort() + "/services/" + SECRET;
    }

    @AfterEach
    void stopSlack() {
        slack.stop(0);
    }

    @Test
    void postsTheAlertWithALinkToTheApp() {
        new SlackAlertNotifier(webhook, "ACME", "https://recon.example.com/").send(alert("ACME"));

        assertThat(received).hasSize(1);
        String text = JsonPath.read(received.get(0), "$.text");
        assertThat(text).isEqualTo("*RUN_FAILED* [ACME] A &lt;b&gt; &amp; c"
                + "\n• run RUN-1: down"
                + "\n<https://recon.example.com/runs/RUN-1|Open in Agentic Recon>");
    }

    @Test
    void leavesTheLinkOutWithoutAPublicAddress() {
        new SlackAlertNotifier(webhook, "ACME", "").send(alert("ACME"));

        String text = JsonPath.read(received.get(0), "$.text");
        assertThat(text).endsWith("down");
    }

    @Test
    void postsOnlyTheChosenCompany() {
        new SlackAlertNotifier(webhook, "ACME", "").send(alert("OTHER"));

        assertThat(received).isEmpty();
    }

    @Test
    void anAlertWaitsUntilACompanyIsChosen() {
        SlackAlertNotifier notifier = new SlackAlertNotifier(webhook, "", "");

        // Failing keeps the alert unsent, so it is tried again once the setting is there.
        assertThatThrownBy(() -> notifier.send(alert("ACME"))).hasMessageContaining("SLACK_COMPANY");
        assertThat(received).isEmpty();
    }

    @Test
    void failsWithoutShowingTheWebhookWhenSlackRefuses() {
        answer = 500;
        SlackAlertNotifier notifier = new SlackAlertNotifier(webhook, "ACME", "");

        assertThatThrownBy(() -> notifier.send(alert("ACME")))
                .hasMessageContaining("500")
                .hasMessageNotContaining(SECRET)
                .hasNoCause();
    }

    @Test
    void failsWithoutShowingTheWebhookWhenSlackIsDown() {
        slack.stop(0);
        SlackAlertNotifier notifier = new SlackAlertNotifier(webhook, "ACME", "");

        assertThatThrownBy(() -> notifier.send(alert("ACME")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(SECRET)
                .hasNoCause();
    }

    /** With the real application.yml, so the setting's name and place are checked too. */
    @Test
    void isOnOnlyWhenTheWebhookIsSet() {
        ApplicationContextRunner app = new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(SlackAlertNotifier.class);

        app.withPropertyValues("SLACK_WEBHOOK_URL=")
                .run(context -> assertThat(context).doesNotHaveBean(AlertNotifier.class));
        app.withPropertyValues("SLACK_WEBHOOK_URL=" + webhook, "SLACK_COMPANY=ACME")
                .run(context -> {
                    context.getBean(AlertNotifier.class).send(alert("ACME"));
                    assertThat(received).hasSize(1);
                });
    }

    private static OperationsAlert alert(String company) {
        return new OperationsAlert(OperationsAlert.Kind.RUN_FAILED, company, "A <b> & c",
                List.of("run RUN-1: down"), "/runs/RUN-1");
    }

}
