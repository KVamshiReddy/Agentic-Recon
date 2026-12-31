package com.agenticrecon.monitoring;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

/**
 * Posts one company's alerts to a Slack channel. On when SLACK_WEBHOOK_URL is
 * set. Only one company, because a channel must not show another company's data.
 */
@Component
@ConditionalOnExpression("!'${app.slack.webhook-url:}'.isBlank()")
@Slf4j
public class SlackAlertNotifier implements AlertNotifier {

    private final RestClient restClient;
    private final String webhook;
    private final String company;
    private final String publicUrl;

    public SlackAlertNotifier(@Value("${app.slack.webhook-url}") String webhook,
                              @Value("${app.slack.company:}") String company,
                              @Value("${app.public-url:}") String publicUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.webhook = webhook.trim();
        this.company = company.trim();
        this.publicUrl = publicUrl.trim().replaceAll("/+$", "");
        if (this.company.isEmpty()) {
            log.warn("SLACK_WEBHOOK_URL is set but SLACK_COMPANY is not, so alerts wait until it is");
        }
    }

    @Override
    public void send(OperationsAlert alert) {
        if (company.isEmpty()) {
            // Not delivered, so the alert is kept and tried again at the next check.
            throw new IllegalStateException("SLACK_COMPANY is not set");
        }
        if (!company.equalsIgnoreCase(alert.companyCode())) {
            return;
        }
        try {
            restClient.post()
                    .uri(webhook)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", textOf(alert)))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Slack answered " + e.getStatusCode());
        } catch (RestClientException e) {
            // Spring's message can contain the secret URL, so it isn't passed on.
            throw new IllegalStateException("Slack could not be reached");
        }
    }

    private String textOf(OperationsAlert alert) {
        StringBuilder text = new StringBuilder();
        // First line: *KIND* [COMPANY] summary  (*...* means bold in Slack)
        text.append("*").append(alert.kind()).append("* [").append(escape(alert.companyCode())).append("] ")
                .append(escape(alert.summary()));
        // Add each detail as a bullet point on a new line
        for (String line : alert.details()) {
            text.append("\n• ").append(escape(line));
        }
        if (alert.page() != null && !publicUrl.isEmpty()) {
            text.append("\n<").append(publicUrl).append(alert.page()).append("|Open in Agentic Recon>");
        }
        return text.toString();
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

}
