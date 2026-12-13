/**
 * CT admin (phones in config platform.admins): material categories, supplier pages (hide a fake one, show it
 * again), what buyers reported, and the platform audit log. Suppliers make their own pages; admins don't.
 */
import { useState, type FormEvent } from 'react'
import { api, type AuditEvent } from '../api'
import { useAction, useLoad, useShell } from '../hooks'
import { auditTargetName, auditActionName, dayTime, stars } from '../format'
import { ConfirmButton, ErrorText, Loading, Page } from '../ui'
import { Sheet } from '../shell'

const views: [string, string][] = [['pages', 'Supplier pages'], ['reports', 'Reports'], ['categories', 'Categories'], ['audit', 'Audit log']]

export default function Admin({ query }: { query: URLSearchParams }) {
  const shell = useShell()
  const view = query.get('view') ?? 'pages'
  if (!shell?.home?.admin) return <Loading error="This is for CT admins." />
  return (
    <Page title="CT admin">
      <ul className="switch" aria-label="Show" style={{ marginBottom: 16 }}>
        {views.map(([v, label]) => <li key={v}><a href={`#/admin?view=${v}`} aria-current={v === view ? 'page' : undefined}>{label}</a></li>)}
      </ul>
      {view === 'pages' && <Pages />}
      {view === 'reports' && <Events load={() => api.reports({ size: 50 })} empty="No reports." keyName="reports" />}
      {view === 'categories' && <Categories />}
      {view === 'audit' && <Events load={() => api.adminAudit({ size: 50 })} empty="Nothing yet." keyName="audit" />}
    </Page>
  )
}

function Pages() {
  const { data, error, reload } = useLoad(api.adminSuppliers, 'admin-suppliers')
  const [hiding, setHiding] = useState<number>()
  const action = useAction()
  if (!data) return <Loading error={error} />
  return (
    <>
      <ErrorText error={action.error} />
      <ul className="list">
        {data.map((s) => (
          <li key={s.id} className="item row num">
            <span>
              <strong>{s.businessName ?? 'No name yet'}</strong>
              <span className="small muted">{s.phone}{s.city ? `, ${s.city}` : ''}. {s.items} {s.items === 1 ? 'item' : 'items'}. {stars(s.rating)}.{s.reports ? '' : ' No reports.'}</span>
              {s.reports > 0 && <span className="small waiting">{s.reports} {s.reports === 1 ? 'report' : 'reports'}</span>}
              {s.hidden && <span className="small waiting">Hidden: {s.hiddenReason}</span>}
            </span>
            <span className="stack" style={{ alignItems: 'flex-end', flex: '0 0 auto' }}>
              <span className={s.hidden ? 'pill wait' : s.listed ? 'pill good' : 'pill'}>{s.hidden ? 'Hidden' : s.listed ? 'Live' : 'Not live'}</span>
              {s.hidden
                ? <ConfirmButton className="btn secondary small-btn" label="Show again" question={`Show ${s.businessName} again?`} yes="Show page"
                    busy={action.busy} onYes={() => void action.run(() => api.unhideSupplier(s.id), reload)} />
                : <button type="button" className="btn secondary small-btn" onClick={() => setHiding(s.id)}>Hide</button>}
            </span>
          </li>
        ))}
      </ul>
      <Sheet open={hiding !== undefined} title="Hide this page" onClose={() => setHiding(undefined)}>
        {hiding !== undefined && <HideForm supplierId={hiding} onDone={() => { setHiding(undefined); reload() }} />}
      </Sheet>
    </>
  )
}

function HideForm({ supplierId, onDone }: { supplierId: number; onDone: () => void }) {
  const [reason, setReason] = useState('')
  const action = useAction()
  const submit = (e: FormEvent) => { e.preventDefault(); void action.run(() => api.hideSupplier(supplierId, reason.trim()), onDone) }
  return (
    <form className="form" onSubmit={submit}>
      <label>Reason<span className="hint">The supplier sees this</span><textarea required maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} /></label>
      <p className="small muted">Buyers stop seeing the page in Find suppliers. Sites that already added this supplier keep their orders.</p>
      <button className="btn" type="submit" disabled={action.busy}>Hide page</button>
      <ErrorText error={action.error} />
    </form>
  )
}

function Categories() {
  const { data, error, reload } = useLoad(api.categories, 'categories')
  const [code, setCode] = useState('')
  const [label, setLabel] = useState('')
  const action = useAction()
  if (!data) return <Loading error={error} />
  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.saveCategory({ code: code.trim().toUpperCase().replace(/\s+/g, '_'), label: label.trim() }), () => { setCode(''); setLabel(''); reload() })
  }
  return (
    <>
      <ul className="chips" style={{ marginBottom: 16 }}>{data.map((c) => <li key={c.code} title={c.code}>{c.label}</li>)}</ul>
      <form className="form panel" onSubmit={submit}>
        <p className="small muted">Add a category, or type an existing code to rename it. Codes can’t be removed, because old orders use them.</p>
        <div className="pair">
          <label>Code<input required maxLength={40} value={code} onChange={(e) => setCode(e.target.value)} placeholder="SOLAR" /></label>
          <label>Name<input required maxLength={60} value={label} onChange={(e) => setLabel(e.target.value)} placeholder="Solar panels" /></label>
        </div>
        <button className="btn" type="submit" disabled={action.busy}>Save category</button>
        <ErrorText error={action.error} />
      </form>
    </>
  )
}

function Events({ load, empty, keyName }: { load: () => Promise<{ items: AuditEvent[] }>; empty: string; keyName: string }) {
  const { data, error } = useLoad(load, keyName)
  if (!data) return <Loading error={error} />
  if (data.items.length === 0) return <p className="muted">{empty}</p>
  return (
    <ul className="list">
      {data.items.map((e) => (
        <li key={e.id} style={{ padding: '10px 0' }} className="stack">
          <span><strong>{auditTargetName[e.target] ?? e.target} {e.targetId}</strong> {auditActionName(e.action)}</span>
          {e.detail && <span className="small">{e.detail}</span>}
          <span className="small muted">{e.byName ?? 'System'}, {dayTime(e.at)}</span>
        </li>
      ))}
    </ul>
  )
}
