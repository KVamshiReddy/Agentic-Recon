package com.agenticrecon.auth;

/**
 * What someone may do. Each role includes everything the roles below it may do
 * (see SecurityConfig.roleHierarchy):
 *
 * <pre>
 *   ADMIN     everything an operator can, plus change the profile and manage
 *             users and API keys of their company
 *   OPERATOR  record trades, load settlements, run reconciliation, work breaks
 *   AGENT     read everything, put breaks under review and escalate them, but
 *             never close one: a person makes the final call
 * </pre>
 *
 * People are ADMIN or OPERATOR. API keys (used by agents and other programs)
 * are AGENT.
 */
public enum Role {
    ADMIN,
    OPERATOR,
    AGENT
}
