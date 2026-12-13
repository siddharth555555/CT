/** Shared screen pieces: page frame (with the phone's top bar), project tabs, the building section drawing, the stock table and the "Needs you" list. */
import { useState, type ReactNode } from 'react'
import type { Role, Stage, Stock } from './api'
import { daysBetween, itemName, qty, stageCodeName, stageName, todayIso, unitName } from './format'
import type { Need } from './rules'
import { Icon, Logo, Sheet, SiteSelect, type IconName } from './shell'
import { useRoute, useShell } from './hooks'

export function Page({ back, title, sub, children, tabs, actions }: {
  back?: { href: string; label: string }
  title: string
  sub?: ReactNode
  children: ReactNode
  tabs?: ReactNode
  /** Laptop only: buttons at the right of the title (the phone shows them in the page instead). */
  actions?: ReactNode
}) {
  return (
    <div className="page">
      <TopBar />
      <header>
        <div>
          {back && <a className="crumb" href={back.href}>{back.label}</a>}
          <h1>{title}</h1>
          {sub && <p className="sub">{sub}</p>}
        </div>
        {actions && <div className="actions">{actions}</div>}
      </header>
      <main>{children}</main>
      {tabs ?? <AppTabs />}
    </div>
  )
}

/**
 * Phone only: bottom tabs on the pages that aren't inside a site (home, find suppliers, dealer accounts,
 * a supplier's own pages, CT admin), so a phone reaches every page the laptop sidebar lists.
 * Shows nothing when the person has only Home to go to.
 */
function AppTabs() {
  const shell = useShell()
  const route = useRoute()
  if (!shell) return null
  const top = route.parts[0]
  const current = top === 'supplier' ? `supplier-${route.parts[1] ?? 'orders'}` : top === 'p' ? 'supplier-orders' : top ?? 'sites'
  const buyer = shell.sites.some((s) => s.myRole === 'OWNER' || s.myRole === 'CONTRACTOR')
  const tabs: [string, string, string, IconName][] = [['sites', 'Home', '#/', 'sites']]
  if (shell.home?.market) tabs.push(['market', 'Suppliers', '#/market', 'search'])
  if (buyer) tabs.push(['dealers', 'Dealers', '#/dealers', 'money'])
  if (shell.isSupplier) {
    tabs.push(['supplier-orders', 'Supply', '#/supplier', 'supply'], ['supplier-payments', 'Payments', '#/supplier/payments', 'money'])
    if (!buyer) tabs.push(['supplier-page', 'My page', '#/supplier/page', 'docs'], ['supplier-sales', 'Sales', '#/supplier/sales', 'stages'])
  }
  if (shell.home?.admin) tabs.push(['admin', 'Admin', '#/admin', 'history'])
  if (tabs.length < 2) return null
  return (
    <nav className="tabs" aria-label="Pages">
      {tabs.slice(0, 5).map(([key, label, href, icon]) => (
        <a key={key} href={href} aria-current={key === current ? 'page' : undefined}><span className="ic"><Icon name={icon} /></span>{label}</a>
      ))}
    </nav>
  )
}

/** Phone only: the logo (back to all sites) and the site dropdown; off a site, who is signed in and Log out. */
function TopBar() {
  const shell = useShell()
  if (!shell) return null
  const onSite = shell.projectId !== undefined && shell.sites.some((p) => p.id === shell.projectId)
  return (
    <div className="topbar">
      <a className="logo-link" href="#/" aria-label="Home"><Logo size={44} /></a>
      <a className="bell" href="#/alerts" aria-label={`Alerts${shell.home?.unread ? `, ${shell.home.unread} new` : ''}`}>
        <Icon name="bell" />{shell.home?.unread ? <span className="badge">{shell.home.unread}</span> : null}
      </a>
      {onSite
        ? <SiteSelect sites={shell.sites} current={shell.projectId} />
        : <>
            <span className="who" style={{ flex: 1 }}>{shell.user.name ?? shell.user.phone}</span>
            <button type="button" className="out" onClick={shell.onLogout}>Log out</button>
          </>}
    </div>
  )
}

/** Shows a load error, or a short placeholder while the first load is in flight. */
export function Loading({ error }: { error?: string }) {
  return error
    ? <div className="page"><main><p className="error" role="alert">{error}</p></main></div>
    : <div className="page"><main><p className="muted" aria-live="polite">Loading…</p></main></div>
}

/**
 * A button that asks "Are you sure?" in a sheet before it acts. For steps that are hard to take back, like
 * saying a payment arrived (it then counts as paid).
 */
export function ConfirmButton({ label, question, detail, yes, onYes, busy, className = 'btn' }: {
  label: string; question: string; detail?: ReactNode; yes: string; onYes: () => void; busy?: boolean; className?: string
}) {
  const [open, setOpen] = useState(false)
  return (
    <>
      <button type="button" className={className} disabled={busy} onClick={() => setOpen(true)}>{label}</button>
      <Sheet open={open} title={question} onClose={() => setOpen(false)}>
        <div className="form">
          {detail && <p>{detail}</p>}
          <div className="btns">
            <button type="button" className="btn" disabled={busy} onClick={() => { setOpen(false); onYes() }}>{yes}</button>
            <button type="button" className="btn secondary" onClick={() => setOpen(false)}>Not now</button>
          </div>
        </div>
      </Sheet>
    </>
  )
}

/** A 1 to 5 star picker made of radio buttons, so it works with a keyboard and a screen reader. */
export function StarPicker({ value, onChange }: { value: number; onChange: (n: number) => void }) {
  return (
    <fieldset className="stars">
      <legend>Rating</legend>
      {[1, 2, 3, 4, 5].map((n) => (
        <label key={n} className={n <= value ? 'on' : undefined}>
          <input type="radio" name="stars" value={n} checked={value === n} onChange={() => onChange(n)} />
          <span aria-hidden="true">★</span><span className="sr">{n} {n === 1 ? 'star' : 'stars'}</span>
        </label>
      ))}
    </fieldset>
  )
}

export function ErrorText({ error }: { error?: string }) {
  return error ? <p className="error" role="alert">{error}</p> : null
}

export type Tab = 'overview' | 'log' | 'stages' | 'orders' | 'money' | 'docs' | 'history'

/**
 * Phone only: the site's five bottom tabs, each an icon in a pill that turns amber when open.
 * Docs and History are linked from the overview (and listed in the laptop sidebar). History (F05) is the
 * owner's only (VIEW_HISTORY in the backend config).
 */
export function ProjectTabs({ projectId, current }: { projectId: number; role?: Role; current: Tab }) {
  const tabs: [Tab, string, string, IconName][] = [
    ['overview', 'Overview', `#/p/${projectId}`, 'overview'],
    ['log', 'Daily log', `#/p/${projectId}/log`, 'log'],
    ['stages', 'Stages', `#/p/${projectId}/stages`, 'stages'],
    ['orders', 'Material', `#/p/${projectId}/orders`, 'orders'],
    ['money', 'Money', `#/p/${projectId}/money`, 'money'],
  ]
  return (
    <nav className="tabs" aria-label="Site sections">
      {tabs.map(([key, label, href, icon]) => (
        <a key={key} href={href} aria-current={key === current ? 'page' : undefined}><span className="ic"><Icon name={icon} /></span>{label}</a>
      ))}
    </nav>
  )
}

function blockClass(s: Stage): string {
  if (s.status === 'DONE') return s.phase === 'PLANNING' ? 'block planning-done' : 'block done'
  return s.status === 'IN_PROGRESS' ? 'block going' : 'block'
}

function blockLabel(s: Stage): string {
  const name = s.name || stageCodeName(s.stageCode)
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
      <Legend items={[['slate', 'Planning done'], ['navy', 'Built'], ['stripes', 'In progress'], ['empty', 'Not started']]} />
    </>
  )
}

/** What a colour means on this screen. Swatches use the shared tints, so a legend always matches the marks it explains. */
export type Swatch = 'good' | 'going' | 'wait' | 'empty' | 'navy' | 'amber' | 'slate' | 'stripes' | 'rust'
export function Legend({ items, label = 'Colour key' }: { items: [Swatch, string][]; label?: string }) {
  return (
    <ul className="legend" aria-label={label}>
      {items.map(([swatch, text]) => <li key={text}><i className={`sw-${swatch}`} aria-hidden="true" />{text}</li>)}
    </ul>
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

/**
 * Stock per item as bars: how much of what came has been used, what is left, and about how many days that lasts
 * at the recent rate (`perDay`, from the daily log). Low stock (3 days or less, or below zero) is flagged.
 */
export function StockBars({ stock, perDay }: { stock: Stock[]; perDay?: Map<string, number> }) {
  if (stock.length === 0) return <p className="muted">Nothing ordered or used yet.</p>
  return (
    <>
    <ul className="list plain">
      {stock.map((s) => {
        const rate = perDay?.get(`${s.item}|${s.unit}`) ?? 0
        const days = rate > 0 && s.inStock > 0 ? Math.floor(s.inStock / rate) : undefined
        const low = s.inStock < 0 || (days !== undefined && days <= 3)
        const usedPct = s.delivered > 0 ? Math.min(100, Math.round((s.used / s.delivered) * 100)) : 0
        return (
          <li key={`${s.item}-${s.unit}`} className="stack" style={{ padding: '12px 0' }}>
            <div className="row">
              <strong style={{ fontWeight: 600 }}>{itemName(s.item)}</strong>
              <strong className={`num${low ? ' waiting' : ''}`}>{qty(s.inStock)} {unitName(s.unit)} left</strong>
            </div>
            <span className="bar" aria-hidden="true"><span className={low ? 'amber' : ''} style={{ width: `${usedPct}%` }} /></span>
            <span className={`small num${low ? ' waiting' : ' muted'}`}>
              {s.inStock < 0 ? 'More logged as used than delivered. ' : ''}
              {days !== undefined ? `About ${days} ${days === 1 ? 'day' : 'days'} at ${qty(rate)} ${unitName(s.unit)} a day. ` : ''}
              Delivered {qty(s.delivered)}, used {qty(s.used)}{s.ordered > s.delivered ? `, ${qty(s.ordered - s.delivered)} more ordered` : ''}.
              {s.confirmed < s.delivered ? ` ${qty(s.delivered - s.confirmed)} not checked yet.` : ''}
            </span>
          </li>
        )
      })}
    </ul>
    <Legend items={[['navy', 'Share of what came that is used'], ['amber', 'Running low (3 days or less)']]} />
    </>
  )
}
