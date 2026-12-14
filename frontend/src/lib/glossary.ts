/** Plain-language definitions, used by the homepage glossary and the hover hints. */
export const GLOSSARY = {
  ledger: {
    term: 'Ledger',
    text: 'Our own record of every trade. It stores share quantities to 8 decimal places, because customers buy fractions of a share (e.g. $50 of a $189 stock).',
  },
  settlement: {
    term: 'Settlement',
    text: 'The clearing house’s confirmation of what actually changed hands. It only works to 2 decimal places, so it rounds our quantities.',
  },
  t1: {
    term: 'T+1',
    text: 'Trades settle one business day after they happen. Trades on Friday settle on Monday; weekends and holidays are skipped.',
  },
  tradeDate: {
    term: 'Trade date',
    text: 'The day the trades happened. Every screen shows one trade date at a time; change it in the top bar.',
  },
  break: {
    term: 'Break',
    text: 'Any symbol where our ledger and the clearing house disagree. Most are tiny rounding leftovers; a few point to a real problem.',
  },
  run: {
    term: 'Reconciliation run',
    text: 'One comparison of the ledger against settlement for a trade date. It records every break it finds. Running a date again replaces the earlier run’s open breaks.',
  },
  autoResolve: {
    term: 'Auto-resolved',
    text: 'A rounding break the system closed by itself, because the difference is fully explained by settlement keeping only 2 decimal places.',
  },
  open: {
    term: 'Open break',
    text: 'A break that still needs a person: detected, under review or escalated.',
  },
  superseded: {
    term: 'Superseded',
    text: 'A break replaced by a newer run of the same trade date. It is kept for the audit trail but needs no action.',
  },
  audit: {
    term: 'Audit trail',
    text: 'Every change to a break, who made it and why. Nothing is ever edited or deleted.',
  },
} as const

export type GlossaryKey = keyof typeof GLOSSARY
