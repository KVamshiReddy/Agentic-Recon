const integer = new Intl.NumberFormat('en-US')

export function count(n: number | null | undefined): string {
  return n === null || n === undefined ? '–' : integer.format(n)
}

/** Backend timestamps are local date-times without a zone: "2026-12-13T20:11:06.123". */
export function dateTime(value: string | null | undefined): string {
  if (!value) return '–'
  return value.replace('T', ' ').slice(0, 19)
}

export function time(value: string | null | undefined): string {
  if (!value) return '–'
  return value.slice(11, 19)
}

export function duration(ms: number | null | undefined): string {
  if (ms === null || ms === undefined) return '–'
  if (ms < 1000) return `${ms} ms`
  return `${(ms / 1000).toFixed(1)} s`
}

export function percent(part: number, whole: number): string {
  if (!whole) return '–'
  return `${Math.round((part / whole) * 100)}%`
}
