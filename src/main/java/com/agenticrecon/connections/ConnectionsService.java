package com.agenticrecon.connections;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.auth.Company;
import com.agenticrecon.auth.CompanyRepository;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.common.error.ServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;

/**
 * Each company's own Slack channel and AI switch.
 *
 * Not transactional as a whole, on purpose: Slack is called before anything is
 * saved, and a slow answer must not hold a database connection.
 */
@Service
@RequiredArgsConstructor
public class ConnectionsService {

    private final CompanyConnectionsRepository repository;
    private final CompanyRepository companyRepository;
    private final SecretBox secretBox;
    private final SlackClient slackClient;
    private final AuditService auditService;
    private final TradingCalendar calendar;

    /** The company's connections, or the defaults when it never changed any. */
    public CompanyConnections get(Long companyId) {
        return repository.findById(companyId).orElse(new CompanyConnections(companyId));
    }

    public boolean aiAllowed(Long companyId) {
        return get(companyId).isAiAllowed();
    }

    public void setAiAllowed(Long companyId, boolean allowed, String actor) {
        CompanyConnections connections = get(companyId);
        if (connections.isAiAllowed() == allowed) {
            return;
        }
        connections.setAiAllowed(allowed);
        repository.save(connections);
        auditService.record(companyId, AuditService.ENTITY_CONNECTION, "AI", allowed ? "SWITCHED_ON" : "SWITCHED_OFF",
                actor, allowed ? "the AI may read this company's breaks" : "the AI no longer reads this company's breaks");
    }

    /** Says hello in the channel first, and keeps the address only if Slack took the message. */
    public void connectSlack(Long companyId, String webhookUrl, String actor) {
        if (!secretBox.ready()) {
            throw new ServiceUnavailableException("This server can't store a Slack address safely yet."
                    + " Ask whoever runs it to set SECRETS_KEY.");
        }
        String webhook = webhookUrl.strip();
        if (!slackClient.isWebhook(webhook)) {
            throw new BadRequestException("That isn't a Slack webhook address."
                    + " It starts with https://hooks.slack.com/services/");
        }
        Company company = companyRepository.findById(companyId).orElseThrow();
        try {
            slackClient.post(webhook, "Agentic Recon is connected. Alerts for "
                    + SlackClient.escape(company.getName()) + " will appear here.");
        } catch (IllegalStateException e) {
            throw new BadRequestException(e.getMessage() + ", so the address was not saved. Check it and try again.");
        }

        CompanyConnections connections = get(companyId);
        connections.setSlackWebhook(secretBox.lock(webhook, owner(companyId)));
        connections.setSlackSetAt(calendar.now());
        connections.setSlackSetBy(actor);
        connections.setSlackProblem(null);
        repository.save(connections);
        auditService.record(companyId, AuditService.ENTITY_CONNECTION, "SLACK", "CONNECTED", actor,
                "alerts go to this company's Slack channel");
    }

    public void testSlack(Long companyId, String actor) {
        Company company = companyRepository.findById(companyId).orElseThrow();
        String problem = null;
        try {
            String webhook = slackWebhook(company.getCode());
            if (webhook == null) {
                throw new ConflictException("Slack isn't connected");
            }
            slackClient.post(webhook, "A test from Agentic Recon, sent by " + SlackClient.escape(actor) + ".");
        } catch (IllegalStateException e) {
            problem = e.getMessage();
        }
        recordSlackResult(company.getCode(), problem);
        if (problem != null) {
            throw new ServiceUnavailableException("The test didn't arrive: " + problem + ".");
        }
    }

    public void disconnectSlack(Long companyId, String actor) {
        CompanyConnections connections = get(companyId);
        if (connections.getSlackWebhook() == null) {
            return;
        }
        connections.setSlackWebhook(null);
        connections.setSlackSetAt(null);
        connections.setSlackSetBy(null);
        connections.setSlackProblem(null);
        repository.save(connections);
        auditService.record(companyId, AuditService.ENTITY_CONNECTION, "SLACK", "DISCONNECTED", actor,
                "alerts go to the log only");
    }

    /**
     * Where the company's alerts go, or null when it has no Slack. Throws an
     * IllegalStateException when there is an address but it can't be read.
     */
    public String slackWebhook(String companyCode) {
        Optional<Company> company = companyRepository.findByCode(companyCode);
        if (company.isEmpty()) {
            return null;
        }
        Long companyId = company.get().getId();
        String locked = get(companyId).getSlackWebhook();
        if (locked == null) {
            return null;
        }
        return secretBox.unlock(locked, owner(companyId));
    }

    /** Remembers whether the last message arrived, for the page. Null: it did. */
    public void recordSlackResult(String companyCode, String problem) {
        Optional<Company> company = companyRepository.findByCode(companyCode);
        if (company.isEmpty()) {
            return;
        }
        CompanyConnections connections = get(company.get().getId());
        if (connections.getSlackWebhook() == null || Objects.equals(connections.getSlackProblem(), problem)) {
            return;
        }
        connections.setSlackProblem(problem);
        repository.save(connections);
    }

    private static String owner(Long companyId) {
        return "slack webhook of company " + companyId;
    }

}
