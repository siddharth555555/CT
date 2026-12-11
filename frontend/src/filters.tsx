/**
 * The one filter bar every list uses: search, status chips, on/off chips, dropdown filters, a date
 * range with presets, and newest/oldest. Its state lives in the URL query (see `setQuery`), so Back,
 * reload and a shared link all keep the filters.
 */
import { useEffect, useId, useState } from 'react'
import { setQuery } from './hooks'
import { addDays, day, rupees, todayIso } from './format'
import { keysOf, type FilterSpec } from './listing'

function startOfWeek(today: string): string {
  const d = new Date(`${today}T00:00:00`)
  const back = (d.getDay() + 6) % 7 // Monday first
  return addDays(today, -back)
}

/** Date presets, worked out from today each time. */
function presets(): { id: string; label: string; from: string; to: string }[] {
  const today = todayIso()
  return [
    { id: 'week', label: 'This week', from: startOfWeek(today), to: today },
    { id: 'month', label: 'This month', from: `${today.slice(0, 8)}01`, to: today },
    { id: '30', label: 'Last 30 days', from: addDays(today, -29), to: today },
    { id: '90', label: 'Last 3 months', from: addDays(today, -89), to: today },
  ]
}

export function FilterBar({ spec, query, noun, total, sum, loading }: {
  spec: FilterSpec
  query: URLSearchParams
  /** Plural noun for the result line, e.g. "orders". */
  noun: string
  total: number
  sum?: number | null
  loading?: boolean
}) {
  const id = useId()
  const active = keysOf(spec).filter((k) => k !== 'sort').some((k) => query.get(k))
  const statusKey = spec.statusKey ?? 'status'
  const statuses = new Set((query.get(statusKey) ?? '').split(',').filter(Boolean))
  const from = query.get('from') ?? ''
  const to = query.get('to') ?? ''
  const preset = presets().find((p) => p.from === from && p.to === to)?.id ?? (from || to ? 'custom' : '')
  const [custom, setCustom] = useState(preset === 'custom')
  const [open, setOpen] = useState(false)
  const fieldKeys = [...(spec.selects ?? []).map((x) => x.key), ...(spec.dates ? ['from', 'to'] : []), 'sort']
  const fieldCount = fieldKeys.filter((k) => query.get(k)).length - (from && to ? 1 : 0)
  const hasFields = !!(spec.selects?.length || spec.dates || spec.sort)

  const toggleStatus = (value: string) => {
    const next = new Set(statuses)
    if (next.has(value)) next.delete(value)
    else next.add(value)
    setQuery({ [statusKey]: [...next].join(',') })
  }

  const choosePreset = (value: string) => {
    setCustom(value === 'custom')
    if (value === 'custom') return
    const p = presets().find((x) => x.id === value)
    setQuery({ from: p?.from, to: p?.to })
  }

  const clear = () => {
    setCustom(false)
    setQuery(Object.fromEntries(keysOf(spec).filter((k) => k !== 'sort').map((k) => [k, undefined])))
  }

  return (
    <div className="filters" role="search" aria-label={`Filter ${noun}`}>
      {spec.search && <SearchBox placeholder={spec.search} initial={query.get('q') ?? ''} />}

      {(spec.statuses || spec.toggles) && (
        <div className="chips-row" role="group" aria-label="Status">
          {spec.toggles?.map((t) => (
            <button key={t.key} type="button" className="chip" aria-pressed={query.get(t.key) === 'true'}
              onClick={() => setQuery({ [t.key]: query.get(t.key) === 'true' ? undefined : 'true' })}>{t.label}</button>
          ))}
          {spec.statuses?.map((s) => (
            <button key={s.value} type="button" className="chip" aria-pressed={statuses.has(s.value)}
              onClick={() => toggleStatus(s.value)}>{s.label}</button>
          ))}
        </div>
      )}

      {hasFields && (
        <button type="button" className="link-button filters-toggle" aria-expanded={open} aria-controls={`${id}-fields`}
          onClick={() => setOpen(!open)}>
          {open ? 'Hide filters' : `More filters${fieldCount > 0 ? ` (${fieldCount} on)` : ''}`}
        </button>
      )}
      <div className={`filter-fields${open ? ' open' : ''}`} id={`${id}-fields`}>
        {spec.selects?.map((sel) => (
          <label key={sel.key}>{sel.label}
            <select value={query.get(sel.key) ?? ''} onChange={(e) => setQuery({ [sel.key]: e.target.value })}>
              <option value="">All</option>
              {sel.options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
        ))}
        {spec.dates && (
          <label>{spec.dates}
            <select value={custom ? 'custom' : preset} onChange={(e) => choosePreset(e.target.value)}>
              <option value="">Any time</option>
              {presets().map((p) => <option key={p.id} value={p.id}>{p.label}</option>)}
              <option value="custom">Pick dates</option>
            </select>
          </label>
        )}
        {spec.dates && (custom || preset === 'custom') && (
          <>
            <label htmlFor={`${id}-from`}>From<input id={`${id}-from`} type="date" value={from} max={to || undefined}
              onChange={(e) => setQuery({ from: e.target.value })} /></label>
            <label htmlFor={`${id}-to`}>To<input id={`${id}-to`} type="date" value={to} min={from || undefined}
              onChange={(e) => setQuery({ to: e.target.value })} /></label>
          </>
        )}
        {spec.sort && (
          <label>Order
            <select value={query.get('sort') ?? 'newest'} onChange={(e) => setQuery({ sort: e.target.value === 'newest' ? undefined : e.target.value })}>
              <option value="newest">Newest first</option>
              <option value="oldest">Oldest first</option>
            </select>
          </label>
        )}
      </div>

      <p className="filter-result small" aria-live="polite">
        {loading ? <span>Loading…</span> : (
          <span>
            <strong className="num">{total}</strong> {total === 1 ? noun.replace(/s$/, '') : noun}
            {sum != null && <>, <strong className="num">{rupees(sum)}</strong> in total</>}
            {from || to ? <span className="muted"> ({from ? day(from) : 'start'} to {to ? day(to) : 'today'})</span> : null}
          </span>
        )}
        {active && <button type="button" className="link-button" onClick={clear}>Clear filters</button>}
      </p>
    </div>
  )
}

/** Search input that writes to the URL 300 ms after typing stops. */
function SearchBox({ placeholder, initial }: { placeholder: string; initial: string }) {
  const [text, setText] = useState(initial)
  // Follow the URL when it changes from outside (Clear filters, Back), not while typing.
  const [seen, setSeen] = useState(initial)
  if (initial !== seen) {
    setSeen(initial)
    setText(initial)
  }
  useEffect(() => {
    if (text === initial) return
    const timer = window.setTimeout(() => setQuery({ q: text || undefined }), 300)
    return () => window.clearTimeout(timer)
  }, [text, initial])
  return (
    <input className="search" type="search" aria-label="Search" placeholder={placeholder} value={text}
      onChange={(e) => setText(e.target.value)} />
  )
}

/** "Show more" under a paged list while rows are left. */
export function MoreButton({ shown, total, loading, onMore }: { shown: number; total: number; loading: boolean; onMore: () => void }) {
  if (shown >= total) return null
  return (
    <button type="button" className="btn secondary more" disabled={loading} onClick={onMore}>
      Show more ({total - shown} left)
    </button>
  )
}
