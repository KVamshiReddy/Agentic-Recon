package com.agenticrecon.connections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One company's own Slack channel, and whether the AI may read its breaks. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "company_connections")
public class CompanyConnections {

    @Id
    @Column(name = "company_id")
    private Long companyId;

    @Column(name = "ai_allowed", nullable = false)
    private boolean aiAllowed = true;

    /** The webhook address, encrypted by {@link SecretBox}. Null when Slack isn't connected. */
    @Column(name = "slack_webhook")
    private String slackWebhook;

    @Column(name = "slack_set_at")
    private LocalDateTime slackSetAt;

    @Column(name = "slack_set_by")
    private String slackSetBy;

    /** Why the last message didn't arrive, or null when it did. */
    @Column(name = "slack_problem")
    private String slackProblem;

    public CompanyConnections(Long companyId) {
        this.companyId = companyId;
    }

}
