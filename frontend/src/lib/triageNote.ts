import type { AuditEntry } from '../api/client'

export interface Finding {
  cause: string
  evidence: string
  nextStep: string
  /** "High", "Medium" or "Low". */
  confidence: string
}

const AI_ACTOR = 'agent:triage'

/** The layout BreakTriageService.note writes. */
const NOTE =
  /\(confidence ([A-Z]+)\)\.\nLikely cause: ([\s\S]*?)\nEvidence: ([\s\S]*?)\nNext step: ([\s\S]*?)\nAn AI suggestion:/

/** What the AI last found about a break, read from its audit trail (oldest first), or null. */
export function latestFinding(trail: AuditEntry[]): Finding | null {
  let finding: Finding | null = null
  for (const entry of trail) {
    if (entry.actor !== AI_ACTOR || entry.action !== 'NOTE' || !entry.detail) continue
    const match = NOTE.exec(entry.detail)
    if (!match) continue
    const [, confidence = '', cause = '', evidence = '', nextStep = ''] = match
    finding = { cause, evidence, nextStep, confidence: confidence.charAt(0) + confidence.slice(1).toLowerCase() }
  }
  return finding
}
