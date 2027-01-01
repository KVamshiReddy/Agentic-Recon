package com.agenticrecon.connections;

import jakarta.validation.constraints.NotBlank;

public record SlackWebhookRequest(
        @NotBlank String webhookUrl
) {

    /** The address is a secret: keep it out of any log that prints this request. */
    @Override
    public String toString() {
        return "SlackWebhookRequest[hidden]";
    }

}
