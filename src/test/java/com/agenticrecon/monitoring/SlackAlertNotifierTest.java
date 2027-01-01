package com.agenticrecon.monitoring;

import com.agenticrecon.connections.ConnectionsService;
import com.agenticrecon.connections.SlackClient;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** What is posted to Slack, against a small local server standing in for Slack. */
class SlackAlertNotifierTest {

    private static final String SECRET = "secret-part";

    private final List<String> received = new ArrayList<>();
    private final ConnectionsService connections = mock(ConnectionsService.class);
    private HttpServer slack;
    private SlackClient client;
    private int answer = 200;

    @BeforeEach
    void startSlack() throws Exception {
        slack = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        slack.createContext("/", exchange -> {
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (answer == 302) {
                exchange.getResponseHeaders().add("Location", "/elsewhere");
            }
            exchange.sendResponseHeaders(answer, -1);
            exchange.close();
        });
        slack.start();
        String base = "http://localhost:" + slack.getAddress().getPort();
        client = new SlackClient(base);
        when(connections.slackWebhook("ACME")).thenReturn(base + "/services/" + SECRET);
    }

    @AfterEach
    void stopSlack() {
        slack.stop(0);
    }

    @Test
    void postsTheAlertWithALinkToTheApp() {
        new SlackAlertNotifier(client, connections, "https://recon.example.com/").send(alert());

        assertThat(received).hasSize(1);
        String text = JsonPath.read(received.get(0), "$.text");
        assertThat(text).isEqualTo("*RUN_FAILED* [ACME] A &lt;b&gt; &amp; c"
                + "\n• run RUN-1: down"
                + "\n<https://recon.example.com/runs/RUN-1|Open in Agentic Recon>");
    }

    @Test
    void leavesTheLinkOutWithoutAPublicAddress() {
        new SlackAlertNotifier(client, connections, "").send(alert());

        String text = JsonPath.read(received.get(0), "$.text");
        assertThat(text).endsWith("down");
    }

    @Test
    void failsWithoutShowingTheWebhookWhenSlackRefusesOrSendsUsElsewhere() {
        SlackAlertNotifier notifier = new SlackAlertNotifier(client, connections, "");
        for (int refusal : new int[]{500, 302}) {
            answer = refusal;
            assertThatThrownBy(() -> notifier.send(alert()))
                    .hasMessageContaining(String.valueOf(refusal))
                    .hasMessageNotContaining(SECRET)
                    .hasNoCause();
        }
        assertThat(received).hasSize(2);
    }

    @Test
    void failsWithoutShowingTheWebhookWhenSlackIsDown() {
        slack.stop(0);
        SlackAlertNotifier notifier = new SlackAlertNotifier(client, connections, "");

        assertThatThrownBy(() -> notifier.send(alert()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(SECRET)
                .hasNoCause();
    }

    private static OperationsAlert alert() {
        return new OperationsAlert(OperationsAlert.Kind.RUN_FAILED, "ACME", "A <b> & c",
                List.of("run RUN-1: down"), "/runs/RUN-1");
    }

}
