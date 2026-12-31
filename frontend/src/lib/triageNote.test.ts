import { describe, expect, it } from 'vitest'
import type { AuditEntry } from '../api/client'
import { latestFinding } from './triageNote'

const NOTE =
  'AI triage, asked for by alice (confidence HIGH).\n' +
  'Likely cause: Duplicate fill\n' +
  'Evidence: Fill B matches fill A.\nBoth are 0.26 shares.\n' +
  'Next step: Cancel fill B.\n' +
  'An AI suggestion: check it before acting on it.'

function entry(actor: string, action: string, detail: string): AuditEntry {
  return { actor, action, detail, createdAt: '2026-12-31T08:00:00' }
}

describe('latestFinding', () => {
  it('reads the parts of the AI note', () => {
    expect(latestFinding([entry('agent:triage', 'NOTE', NOTE)])).toEqual({
      cause: 'Duplicate fill',
      evidence: 'Fill B matches fill A.\nBoth are 0.26 shares.',
      nextStep: 'Cancel fill B.',
      confidence: 'High',
    })
  })

  it('reads a note carried over from an earlier run', () => {
    const carried = 'Carried over from BRK-1, unchanged in this run.\n' + NOTE
    expect(latestFinding([entry('agent:triage', 'NOTE', carried)])?.cause).toBe('Duplicate fill')
  })

  it('takes the newest note when there are several', () => {
    const newer = NOTE.replace('Duplicate fill', 'Wrong trade date')
    const trail = [entry('agent:triage', 'NOTE', NOTE), entry('agent:triage', 'NOTE', newer)]
    expect(latestFinding(trail)?.cause).toBe('Wrong trade date')
  })

  it('ignores notes the AI did not write, even if they look like one', () => {
    expect(latestFinding([entry('alice', 'NOTE', NOTE), entry('system', 'DETECTED', 'category=CRITICAL')])).toBeNull()
  })

  it('gives nothing for an AI note it cannot read', () => {
    expect(latestFinding([entry('agent:triage', 'NOTE', 'something else')])).toBeNull()
  })
})
