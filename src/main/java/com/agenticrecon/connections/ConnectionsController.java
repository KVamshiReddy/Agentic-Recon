package com.agenticrecon.connections;

import com.agenticrecon.auth.InviteMailer;
import com.agenticrecon.auth.SignedInUser;
import com.agenticrecon.triage.BreakTriager;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The admin's company's Slack channel and AI switch. ADMIN only. */
@RestController
@RequestMapping("/api/admin/connections")
@RequiredArgsConstructor
public class ConnectionsController {

    private final ConnectionsService connectionsService;
    private final SecretBox secretBox;
    private final BreakTriager breakTriager;
    private final InviteMailer inviteMailer;

    @GetMapping
    public ConnectionsResponse get(@AuthenticationPrincipal SignedInUser admin) {
        CompanyConnections connections = connectionsService.get(admin.companyId());
        ConnectionsResponse.ServerSetup server = null;
        if (admin.platformAdmin()) {
            server = new ConnectionsResponse.ServerSetup(
                    breakTriager.enabled() ? List.of() : List.of("AI_CHAT_MODEL"),
                    inviteMailer.missingSettings(),
                    secretBox.ready() ? List.of() : List.of("SECRETS_KEY"));
        }
        return new ConnectionsResponse(breakTriager.enabled(), connections.isAiAllowed(), secretBox.ready(),
                connections.getSlackWebhook() != null, connections.getSlackSetAt(), connections.getSlackSetBy(),
                connections.getSlackProblem(), server);
    }

    /** Whether the AI may read the company's breaks. Off stops every use of it, the automatic ones too. */
    @PutMapping("/ai")
    public ConnectionsResponse switchAi(@AuthenticationPrincipal SignedInUser admin,
                                        @Valid @RequestBody AiSwitchRequest request) {
        connectionsService.setAiAllowed(admin.companyId(), request.enabled(), admin.actor());
        return get(admin);
    }

    /** Connects the company's Slack channel. Posts a hello there first; the address is never shown again. */
    @PutMapping("/slack")
    public ConnectionsResponse connectSlack(@AuthenticationPrincipal SignedInUser admin,
                                            @Valid @RequestBody SlackWebhookRequest request) {
        connectionsService.connectSlack(admin.companyId(), request.webhookUrl(), admin.actor());
        return get(admin);
    }

    @PostMapping("/slack/test")
    public ConnectionsResponse testSlack(@AuthenticationPrincipal SignedInUser admin) {
        connectionsService.testSlack(admin.companyId(), admin.actor());
        return get(admin);
    }

    @DeleteMapping("/slack")
    public ConnectionsResponse disconnectSlack(@AuthenticationPrincipal SignedInUser admin) {
        connectionsService.disconnectSlack(admin.companyId(), admin.actor());
        return get(admin);
    }

}
