package com.agenticrecon.monitoring;

import com.agenticrecon.connections.ConnectionsService;
import com.agenticrecon.connections.SlackClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Posts each company's alerts to the Slack channel it connected, if it has one. */
@Component
public class SlackAlertNotifier implements AlertNotifier {

    private final SlackClient slackClient;
    private final ConnectionsService connectionsService;
    private final String publicUrl;

    public SlackAlertNotifier(SlackClient slackClient, ConnectionsService connectionsService,
                              @Value("${app.public-url:}") String publicUrl) {
        this.slackClient = slackClient;
        this.connectionsService = connectionsService;
        this.publicUrl = publicUrl.trim().replaceAll("/+$", "");
    }

    @Override
    public void send(OperationsAlert alert) {
        try {
            String webhook = connectionsService.slackWebhook(alert.companyCode());
            if (webhook == null) {
                return;
            }
            slackClient.post(webhook, textOf(alert));
        } catch (IllegalStateException e) {
            // Shown to the company's admin. Thrown on, so the alert is kept and tried again.
            connectionsService.recordSlackResult(alert.companyCode(), e.getMessage());
            throw e;
        }
        connectionsService.recordSlackResult(alert.companyCode(), null);
    }

    private String textOf(OperationsAlert alert) {
        StringBuilder text = new StringBuilder();
        // First line: *KIND* [COMPANY] summary  (*...* means bold in Slack)
        text.append("*").append(alert.kind()).append("* [").append(SlackClient.escape(alert.companyCode()))
                .append("] ").append(SlackClient.escape(alert.summary()));
        // Add each detail as a bullet point on a new line
        for (String line : alert.details()) {
            text.append("\n• ").append(SlackClient.escape(line));
        }
        if (alert.page() != null && !publicUrl.isEmpty()) {
            text.append("\n<").append(publicUrl).append(alert.page()).append("|Open in Agentic Recon>");
        }
        return text.toString();
    }

}
