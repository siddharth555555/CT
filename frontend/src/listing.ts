/**
 * List filter specs and the URL-query helpers that go with them (kept apart from the FilterBar
 * component so both screens and the bar can import them).
 */
import type { ListQuery } from './api'

export interface Option { value: string; label: string }

export interface FilterSpec {
  /** Placeholder for the search box; leave out for no search. */
  search?: string
  /** Multi-select chips, sent as status=A,B (or under `statusKey`). */
  statuses?: Option[]
  statusKey?: string
  /** On/off chips, each sent as key=true. */
  toggles?: { key: string; label: string }[]
  /** Dropdowns, each sent as key=value. */
  selects?: { key: string; label: string; options: Option[] }[]
  /** What the date range filters on ("Placed", "Paid"); leave out for no dates. */
  dates?: string
  /** Show the newest/oldest choice. */
  sort?: boolean
}

/** The keys a spec writes, so a screen can turn the URL query into an API query. */
export function keysOf(spec: FilterSpec): string[] {
  return [
    'q', 'from', 'to', 'sort',
    ...(spec.statuses ? [spec.statusKey ?? 'status'] : []),
    ...(spec.toggles ?? []).map((t) => t.key),
    ...(spec.selects ?? []).map((s) => s.key),
  ]
}

/** The API query for a spec, read from the URL query. */
export function listQuery(spec: FilterSpec, query: URLSearchParams): ListQuery {
  const out: ListQuery = {}
  for (const key of keysOf(spec)) {
    const value = query.get(key)
    if (value) out[key] = value
  }
  return out
}

/** A stable string for reloading when the filters change. */
export function filterKey(spec: FilterSpec, query: URLSearchParams): string {
  return JSON.stringify(listQuery(spec, query))
}

/** Client-side text match for short lists that are filtered in the browser. */
export function matches(text: string | null | undefined, q: string | null): boolean {
  return !q || (text ?? '').toLowerCase().includes(q.toLowerCase())
}
