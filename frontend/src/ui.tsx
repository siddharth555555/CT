/** Shared screen pieces: page frame, project tabs, the building section drawing, the stock table and the "Needs you" list. */
import type { ReactNode } from 'react'
import type { Role, Stage, Stock } from './api'
import { daysBetween, itemName, qty, stageCodeName, stageName, todayIso, unitName } from './format'
import type { Need } from './rules'

export function Page({ back, title, sub, children, tabs }: {
  back?: { href: string; label: string }
  title: string
  sub?: ReactNode
  children: ReactNode
  tabs?: ReactNode
}) {
  return (
    <div className="page">
      <header>
        {back && <a className="back" href={back.href}>{back.label}</a>}
        <h1>{title}</h1>
        {sub && <p className="muted" style={{ marginTop: 6, fontSize: 15 }}>{sub}</p>}
      </header>
      <main>{children}</main>
      {tabs}
    </div>
  )
}

/** Shows a load error, or a short placeholder while the first load is in flight. */
export function Loading({ error }: { error?: string }) {
  return error
    ? <div className="page"><main><p className="error" role="alert">{error}</p></main></div>
    : <div className="page"><main><p className="muted" aria-live="polite">Loading…</p></main></div>
}

export function ErrorText({ error }: { error?: string }) {
  return error ? <p className="error" role="alert">{error}</p> : null
}

export type Tab = 'overview' | 'log' | 'stages' | 'orders' | 'money' | 'docs' | 'history'

/** The project's sections. Docs is the site's document vault. History (F05) is the owner's only (VIEW_HISTORY in the backend config). */
export function ProjectTabs({ projectId, role, current }: { projectId: number; role: Role; current: Tab }) {
  const tabs: [Tab, string, string][] = [
    ['overview', 'Overview', `#/p/${projectId}`],
    ['log', 'Daily log', `#/p/${projectId}/log`],
    ['stages', 'Stages', `#/p/${projectId}/stages`],
    ['orders', 'Orders', `#/p/${projectId}/orders`],
    ['money', 'Money', `#/p/${projectId}/money`],
    ['docs', 'Docs', `#/p/${projectId}/docs`],
    ...(role === 'OWNER' ? [['history', 'History', `#/p/${projectId}/history`] as [Tab, string, string]] : []),
  ]
  return (
    <nav className="tabs" aria-label="Project">
      {tabs.map(([key, label, href]) => (
        <a key={key} href={href} aria-current={key === current ? 'page' : undefined}>{label}</a>
      ))}
    </nav>
  )
}

function blockClass(s: Stage): string {
  if (s.status === 'DONE') return s.phase === 'PLANNING' ? 'block planning-done' : 'block done'
  return s.status === 'IN_PROGRESS' ? 'block going' : 'block'
}

function blockLabel(s: Stage): string {
  const name = stageCodeName(s.stageCode)
  if (s.status !== 'IN_PROGRESS' || !s.startedOn || s.waitDays === 0) return name
  const dayN = Math.min(daysBetween(s.startedOn, todayIso()) + 1, s.waitDays)
  return `${name}, day ${dayN} of ${s.waitDays}`
}

/**
 * The building drawn as a section: planning on top, one row per floor (top floor first),
 * shared structure work at the bottom, and finishing as its own row. Each block links to its stage.
 */
export function BuildingSection({ projectId, stages }: { projectId: number; stages: Stage[] }) {
  const floors = [...new Set(stages.filter((s) => s.floor != null).map((s) => s.floor as number))].sort((a, b) => b - a)
  const rows: { label: string; stages: Stage[] }[] = [
    { label: 'Planning', stages: stages.filter((s) => s.phase === 'PLANNING') },
    ...floors.map((f) => ({ label: f === 0 ? 'Ground' : `Floor ${f}`, stages: stages.filter((s) => s.floor === f) })),
    { label: 'Below', stages: stages.filter((s) => s.phase === 'STRUCTURE' && s.floor == null) },
    { label: 'Finishing', stages: stages.filter((s) => (s.phase === 'FINISHING' || s.phase === 'HANDOVER') && s.floor == null) },
  ].filter((r) => r.stages.length > 0)

  return (
    <>
      <div className="section-drawing">
        {rows.map((row) => (
          <div className="floor" key={row.label}>
            <span>{row.label}</span>
            <div className="blocks">
              {row.stages.map((s) => (
                <a key={s.id} className={blockClass(s)} href={`#/p/${projectId}/stages/${s.id}`} title={stageName(s)}>
                  {blockLabel(s)}
                </a>
              ))}
            </div>
          </div>
        ))}
      </div>
      <ul className="legend">
        <li><i style={{ background: 'var(--cured)' }} />Planning done</li>
        <li><i style={{ background: 'var(--graphite)' }} />Built</li>
        <li><i style={{ background: 'repeating-linear-gradient(135deg,#2C5FA8 0 3px,#4D77B6 3px 6px)' }} />In progress</li>
        <li><i style={{ background: 'var(--empty)', border: '1px solid var(--slab)' }} />Not started</li>
      </ul>
    </>
  )
}

export function NeedsList({ needs }: { needs: Need[] }) {
  if (needs.length === 0) return <p className="muted">Nothing is waiting for you.</p>
  return (
    <ul className="list">
      {needs.map((n) => (
        <li key={n.key}>
          <a className="item" href={n.href}>
            <span aria-hidden="true" className={n.waiting ? 'dot wait' : 'dot'} />
            <span><strong>{n.title}</strong><span className="small muted num">{n.detail}</span></span>
          </a>
        </li>
      ))}
    </ul>
  )
}

/** Stock per item: ordered, delivered, checked on site, used (daily log) and left. Negative "left" is flagged. */
export function StockTable({ stock }: { stock: Stock[] }) {
  if (stock.length === 0) return <p className="muted">Nothing ordered or used yet.</p>
  return (
    <div className="table-box">
      <table className="t num">
        <thead><tr><th scope="col">Item</th><th scope="col" className="r">Ordered</th><th scope="col" className="r">Delivered</th>
          <th scope="col" className="r">Checked</th><th scope="col" className="r">Used</th><th scope="col" className="r">Left</th></tr></thead>
        <tbody>
          {stock.map((s) => (
            <tr key={`${s.item}-${s.unit}`}><td>{itemName(s.item)} <span className="muted">({unitName(s.unit)})</span></td>
              <td className="r">{qty(s.ordered)}</td><td className="r">{qty(s.delivered)}</td><td className="r">{qty(s.confirmed)}</td>
              <td className="r">{qty(s.used)}</td><td className={s.inStock < 0 ? 'r waiting' : 'r'}>{qty(s.inStock)}</td></tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
