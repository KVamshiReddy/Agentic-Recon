import { useEffect, useRef, useState, type CSSProperties, type PointerEvent, type ReactNode } from 'react'
import { clsx } from 'clsx'

/*
 * The logo and the product's artwork, drawn in code so it stays sharp, loads
 * at once and can move. Everything shows the same idea: our ledger (oxblood)
 * and the clearing house (blue) lining up, and the slivers that don't.
 * The movements are in index.css, under "artwork".
 */

/** CSS custom properties such as --drift, which React's style type doesn't know. */
function vars(values: Record<string, string | number>): CSSProperties {
  return values as CSSProperties
}

// ---------------------------------------------------------------- logo

/**
 * An equals sign. The top bar is our ledger, the bottom bar the clearing
 * house, and the orange sliver is the part only our ledger has: the digits
 * settlement drops.
 */
export function Logo({ className, onDark }: { className?: string; onDark?: boolean }) {
  return (
    <svg viewBox="2 5 28 22" className={className} aria-hidden>
      <rect x="3" y="7" width="18" height="7" rx="1" fill={onDark ? '#ffffff' : 'var(--ledger)'} />
      <rect className="logo-sliver" x="23" y="7" width="6" height="7" rx="1" fill={onDark ? '#f0a06a' : 'var(--series-2)'} />
      <rect x="3" y="18" width="18" height="7" rx="1" fill={onDark ? '#9fc3e6' : 'var(--house)'} />
    </svg>
  )
}

/** The logo with the product's name. */
export function Brand({ onDark, className }: { onDark?: boolean; className?: string }) {
  return (
    <span className={clsx('flex items-center gap-2.5', className)}>
      <Logo onDark={onDark} className="h-[22px] w-7 shrink-0" />
      <span className={clsx('display text-[17px] leading-none font-semibold whitespace-nowrap', onDark ? 'text-white' : 'text-ink')}>
        Agentic Recon
      </span>
    </span>
  )
}

// ------------------------------------------------------------ two sides

/** How long each pair of bars is. */
const PAIRS = [92, 148, 206, 176, 232, 118, 188, 152, 214, 134, 172, 104]
/** The pair that doesn't match: our bar is longer than theirs. */
const ODD_ONE = 5
const ROW = 27

/**
 * The large artwork: twelve pairs of bars that drift apart and line up again,
 * dropping their slivers. One pair stays different and turns orange.
 */
export function TwoSides({ onDark, className }: { onDark?: boolean; className?: string }) {
  const box = useRef<HTMLDivElement>(null)
  const ledger = onDark ? '#c4505c' : 'var(--ledger)'
  const house = onDark ? '#6f9fce' : 'var(--house)'
  const rule = onDark ? 'rgba(255,255,255,0.16)' : 'var(--line)'
  const orange = onDark ? '#f08a4b' : 'var(--series-2)'

  const lean = (e: PointerEvent) => {
    const area = e.currentTarget.getBoundingClientRect()
    const position = ((e.clientX - area.left) / area.width) * 2 - 1
    box.current?.style.setProperty('--lean', position.toFixed(2))
  }

  return (
    <div
      ref={box}
      className={className}
      onPointerMove={lean}
      onPointerLeave={() => box.current?.style.setProperty('--lean', '0')}
      aria-hidden
    >
      <svg viewBox="0 0 560 348" className="h-full w-full">
        <line x1="280" x2="280" y1="4" y2="344" stroke={rule} strokeDasharray="2 5" />
        {PAIRS.map((width, i) => {
          const y = 14 + i * ROW
          const odd = i === ODD_ONE
          const drift = 14 + ((i * 37) % 46)
          const delay = `${-(i % 4) * 0.16}s`
          return (
            <g key={i}>
              <line
                className={odd ? undefined : 'art-link'}
                style={{ animationDelay: delay }}
                x1="262"
                x2="298"
                y1={y + 7}
                y2={y + 7}
                stroke={odd ? orange : rule}
                strokeWidth={odd ? 1.5 : 1}
                strokeDasharray={odd ? '3 3' : undefined}
              />
              <g className="art-lean-ledger">
                <g className="art-ledger" style={{ ...vars({ '--drift': `${-drift}px` }), animationDelay: delay }}>
                  <rect x={262 - width - (odd ? 54 : 0)} y={y} width={width} height="14" rx="1" fill={ledger} />
                  {odd && <rect x={262 - 50} y={y} width="50" height="14" rx="1" fill={orange} />}
                </g>
              </g>
              {!odd && (
                <g className="art-lean-ledger">
                  <rect
                    className="art-sliver"
                    style={{
                      ...vars({
                        '--fall-x': `${((i * 7) % 11) - 5}px`,
                        '--fall-y': `${40 + ((i * 13) % 30)}px`,
                        '--spin': `${((i * 31) % 90) - 45}deg`,
                      }),
                      animationDelay: delay,
                    }}
                    x="265"
                    y={y + 3}
                    width="7"
                    height="8"
                    fill={orange}
                  />
                </g>
              )}
              <g className="art-lean-house">
                <g className="art-house" style={{ ...vars({ '--drift': `${-drift}px` }), animationDelay: delay }}>
                  <rect x="298" y={y} width={width} height="14" rx="1" fill={house} />
                </g>
              </g>
            </g>
          )
        })}
      </svg>
    </div>
  )
}

// ---------------------------------------------------------- four steps

export type StepName = 'detect' | 'explain' | 'fix' | 'prove'

/** One small picture for each step: detect, explain, fix, prove. */
export function StepArt({ step, className }: { step: StepName; className?: string }) {
  return (
    <svg viewBox="0 0 240 150" className={className} aria-hidden>
      {step === 'detect' && <Detect />}
      {step === 'explain' && <Explain />}
      {step === 'fix' && <Fix />}
      {step === 'prove' && <Prove />}
    </svg>
  )
}

/** A scan line passes the rows; one row sticks out. */
function Detect() {
  const rows = [0, 1, 2, 3, 4, 5, 6]
  return (
    <>
      {rows.map((i) => (
        <g key={i}>
          <rect x={i === 3 ? 28 : 46} y={21 + i * 16} width={i === 3 ? 84 : 66} height="9" rx="1" fill={i === 3 ? 'var(--series-2)' : 'var(--ledger)'} />
          <rect x="128" y={21 + i * 16} width="66" height="9" rx="1" fill="var(--house)" />
        </g>
      ))}
      <line
        className="art-scan"
        style={vars({ '--scan-from': '-84px', '--scan-to': '84px' })}
        x1="120"
        x2="120"
        y1="12"
        y2="138"
        stroke="var(--ink)"
        strokeWidth="1.5"
      />
    </>
  )
}

/** The odd row, up close: the same block twice, read piece by piece. */
function Explain() {
  const cells = [0, 1, 2, 3, 4]
  return (
    <>
      <rect x="42" y="38" width="74" height="30" rx="1" fill="var(--ledger)" />
      <rect x="124" y="38" width="74" height="30" rx="1" fill="none" stroke="var(--series-2)" strokeWidth="2" strokeDasharray="5 4" />
      {cells.map((i) => (
        <rect key={i} className="art-read" style={{ animationDelay: `${i * 0.16}s` }} x={132 + i * 12.5} y="46" width="8" height="14" fill="var(--series-2)" />
      ))}
      <path d="M79 78v10h82V78" fill="none" stroke="var(--axis)" strokeWidth="1.5" />
      <path d="M120 88v14" stroke="var(--axis)" strokeWidth="1.5" />
      <rect x="83" y="102" width="74" height="16" rx="1" fill="var(--house)" />
    </>
  )
}

/** The extra block is lifted out, and what is left matches. */
function Fix() {
  return (
    <>
      <rect x="42" y="56" width="84" height="18" rx="1" fill="var(--ledger)" />
      <rect className="art-lift" x="130" y="56" width="58" height="18" rx="1" fill="var(--series-2)" />
      <rect x="42" y="84" width="84" height="18" rx="1" fill="var(--house)" />
      <line x1="128" x2="128" y1="44" y2="114" stroke="var(--good)" strokeWidth="1.5" strokeDasharray="3 4" />
    </>
  )
}

/** Every row lines up, each step on the record. */
function Prove() {
  const rows = [0, 1, 2, 3]
  return (
    <>
      <line x1="120" x2="120" y1="20" y2="130" stroke="var(--good)" strokeWidth="1.5" />
      {rows.map((i) => (
        <g key={i}>
          <g className="art-ledger" style={{ ...vars({ '--drift': '-16px' }), animationDelay: `${-i * 0.2}s` }}>
            <rect x="42" y={26 + i * 28} width="66" height="12" rx="1" fill="var(--ledger)" />
          </g>
          <g className="art-house" style={{ ...vars({ '--drift': '-16px' }), animationDelay: `${-i * 0.2}s` }}>
            <rect x="132" y={26 + i * 28} width="66" height="12" rx="1" fill="var(--house)" />
          </g>
          <circle cx="120" cy={32 + i * 28} r="6" fill="var(--good)" />
          <path d={`M117 ${32 + i * 28}l2.200 2.400 4-4.600`} fill="none" stroke="#fff" strokeWidth="1.600" />
        </g>
      ))}
    </>
  )
}

// -------------------------------------------------------------- status

export type StatusMood = 'waiting' | 'attention' | 'clear'

/**
 * How the day looks: blocks resting on a line when all is clear, some of them
 * floating above it when breaks need a person, outlines when there is nothing
 * to compare yet.
 */
export function StatusArt({ mood, floating = 3, className }: { mood: StatusMood; floating?: number; className?: string }) {
  const slots = [0, 1, 2, 3, 4, 5, 6]
  const order = [3, 1, 5, 2, 4, 0, 6]
  const up = mood === 'attention' ? order.slice(0, Math.max(1, Math.min(floating, 5))) : []
  return (
    <svg viewBox="0 0 220 120" className={className} aria-hidden>
      {slots.map((i) => {
        const x = 13 + i * 28
        const isUp = up.includes(i)
        return (
          <g key={i} className="art-settle" style={{ animationDelay: `${i * 60}ms` }}>
            <rect x={x} y="80" width="24" height="12" rx="1" fill={mood === 'waiting' ? 'none' : 'var(--house)'} stroke={mood === 'waiting' ? 'var(--axis)' : 'none'} strokeDasharray="3 3" />
            {isUp ? (
              <g className="art-bob" style={{ animationDelay: `${-i * 0.7}s` }}>
                <line x1={x + 12} x2={x + 12} y1={48 - (i % 3) * 11} y2="76" stroke="var(--axis)" strokeDasharray="2 3" />
                <rect x={x} y={36 - (i % 3) * 11} width="24" height="12" rx="1" fill="var(--series-2)" />
              </g>
            ) : (
              <rect x={x} y="64" width="24" height="12" rx="1" fill={mood === 'waiting' ? 'none' : 'var(--ledger)'} stroke={mood === 'waiting' ? 'var(--axis)' : 'none'} strokeDasharray="3 3" />
            )}
          </g>
        )
      })}
      <line x1="8" x2="212" y1="98" y2="98" stroke={mood === 'clear' ? 'var(--good)' : 'var(--axis)'} strokeWidth="1.5" />
    </svg>
  )
}

/** The two sides slide together, then a check mark draws itself. */
export function MatchedArt({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 150 72" className={className} aria-hidden>
      <rect className="art-meet-left" x="8" y="20" width="84" height="13" rx="1" fill="var(--ledger)" />
      <rect className="art-meet-right" x="8" y="39" width="84" height="13" rx="1" fill="var(--house)" />
      <circle cx="122" cy="36" r="17" fill="color-mix(in srgb, var(--good) 14%, white)" />
      <path className="draw" pathLength={1} d="M114 36.500l5.500 6 11-12.500" fill="none" stroke="var(--good)" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

/** Moving while the app or the AI reads: a wave along a row of figures. */
export function ReadingArt({ className }: { className?: string }) {
  const bars = Array.from({ length: 24 }, (_, i) => i)
  return (
    <svg viewBox="0 0 192 20" className={className} aria-hidden>
      {bars.map((i) => (
        <rect
          key={i}
          className="art-read"
          style={{ animationDelay: `${i * 0.05}s` }}
          x={i * 8}
          y={i % 3 === 0 ? 2 : 5}
          width="4"
          height={i % 3 === 0 ? 16 : 10}
          fill={i < 12 ? 'var(--ledger)' : 'var(--house)'}
        />
      ))}
    </svg>
  )
}

// -------------------------------------------------------------- reveal

/** Holds its children back until they are scrolled into view, once. */
export function Reveal({ children, className, delay = 0 }: { children: ReactNode; className?: string; delay?: number }) {
  const ref = useRef<HTMLDivElement>(null)
  const [seen, setSeen] = useState(false)

  useEffect(() => {
    const element = ref.current
    if (!element) return
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          setSeen(true)
          observer.disconnect()
        }
      },
      { threshold: 0.2 },
    )
    observer.observe(element)
    return () => observer.disconnect()
  }, [])

  return (
    <div ref={ref} className={clsx('reveal', seen && 'seen', className)} style={{ animationDelay: `${delay}ms` }}>
      {children}
    </div>
  )
}
