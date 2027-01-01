package com.agenticrecon.connections;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Posts messages to Slack incoming webhooks. The address is a secret, so no
 * error from here contains it.
 */
@Component
public class SlackClient {

    private final RestClient restClient;
    private final Pattern webhookPattern;

    /** @param baseUrl Slack's address; another one only in tests */
    public SlackClient(@Value("${app.slack.base-url}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.webhookPattern = Pattern.compile(Pattern.quote(baseUrl) + "/services/[A-Za-z0-9/_-]{1,200}");
    }

    /**
     * Whether this is the address of a Slack webhook. Nothing else is ever
     * called, so nobody can use this server to reach other addresses.
     */
    public boolean isWebhook(String url) {
        return webhookPattern.matcher(url).matches();
    }

    /** Throws an IllegalStateException, with a message fit for people, when Slack didn't take it. */
    public void post(String webhook, String text) {
        HttpStatusCode status;
        try {
            status = restClient.post()
                    .uri(webhook)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", text))
                    .retrieve()
                    .toBodilessEntity()
                    .getStatusCode();
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Slack answered " + e.getStatusCode().value());
        } catch (RestClientException e) {
            // Spring's message can contain the secret address, so it isn't passed on.
            throw new IllegalStateException("Slack could not be reached");
        }
        if (!status.is2xxSuccessful()) {
            throw new IllegalStateException("Slack answered " + status.value());
        }
    }

    /** Slack's three special characters. */
    public static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

}
