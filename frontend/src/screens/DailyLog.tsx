/**
 * The contractor's "used today" log (F18), built to be quick on a phone: every item on site is a
 * − and + stepper with the stock left under it, with an optional note and site photos. Other roles see the same day read-only, and
 * everyone sees past days below. Choose another day with `?date=yyyy-mm-dd`.
 */
import { useState, type FormEvent } from 'react'
import { api, type DailyLog as Log, type Role, type Stock, type UsedItem } from '../api'
import { setQuery, useAction, useLoad, usePaged } from '../hooks'
import { MoreButton } from '../filters'
import { addDays, day, itemName, qty, todayIso, unitName, units } from '../format'
import { canLogWork } from '../rules'
import { ErrorText, Loading, Page, ProjectTabs } from '../ui'
import { Attachments } from '../attachments'
import { Icon } from '../shell'

const key = (i: { item: string; unit: string }) => `${i.item}|${i.unit}`

export default function DailyLog({ projectId, role, me, query }: { projectId: number; role: Role; me: number; query: URLSearchParams }) {
  const today = todayIso()
  const date = query.get('date') || today
  const { data, error, reload } = useLoad(() => Promise.all([
    api.project(projectId), api.dailyLog(projectId, date), api.stock(projectId),
    api.suppliers(projectId).catch(() => []),
  ]), `log-${projectId}-${date}`)
  const past = usePaged((page) => api.dailyLogs(projectId, { page, size: 10 }), `logs-${projectId}-${data?.[1]?.updatedAt ?? ''}`)

  if (!data) return <Loading error={error} />
  const [project, log, stock, suppliers] = data
  // A day not logged yet is open if it is in the window; the backend has the final say.
  const open = log ? log.editable : date <= today && date >= addDays(today, -1)
  const canEdit = canLogWork(role) && project.status === 'ACTIVE' && open
  const extraItems = [...new Set(suppliers.flatMap((s) => s.items))]

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Daily log"
      sub={date === today ? `Today, ${day(date)}` : day(date)}
      tabs={<ProjectTabs projectId={projectId} role={role} current="log" />}>
      <div className="chips-row" role="group" aria-label="Day">
        <button type="button" className="chip" aria-pressed={date === today} onClick={() => setQuery({ date: undefined })}>Today</button>
        <button type="button" className="chip" aria-pressed={date === addDays(today, -1)} onClick={() => setQuery({ date: addDays(today, -1) })}>Yesterday</button>
      </div>

      <div className="wide-row">
        <div className="stack" style={{ gap: 20 }}>
          {canEdit
            ? <LogForm key={`${date}-${log?.updatedAt ?? 'new'}`} projectId={projectId} date={date} log={log} stock={stock} extraItems={extraItems} onSaved={reload} />
            : <LogView log={log} why={!canLogWork(role) ? undefined : project.status !== 'ACTIVE' ? 'Logging starts once site work has started.' : 'This day can’t be changed any more.'} />}

          {log && (
            <section aria-labelledby="photos">
              <h2 id="photos">Site photos</h2>
              {log.attachments.length === 0 && !(canEdit && log.editable) && <p className="muted">No photos.</p>}
              <Attachments projectId={projectId} me={me} title="Photos of the day" files={log.attachments}
                open={canLogWork(role) && log.editable} after={reload} hint="Optional: show the work or the material used."
                add={(file, name) => api.addDailyLogFile(projectId, date, file, name)} />
            </section>
          )}
        </div>

        <section aria-labelledby="past">
          <h2 id="past">Past days</h2>
          <ErrorText error={past.error} />
          {past.items.length === 0 ? (past.loading ? null : <p className="muted">Nothing logged yet.</p>) : (
            <ul className="list">
              {past.items.map((l) => (
                <li key={l.id}>
                  <a className="item" href={`#/p/${projectId}/log?date=${l.date}`} aria-current={l.date === date ? 'true' : undefined}>
                    <span><strong>{day(l.date)}</strong>
                      <span className="small muted num">{summary(l)}</span></span>
                  </a>
                </li>
              ))}
            </ul>
          )}
          <MoreButton shown={past.items.length} total={past.total} loading={past.loading} onMore={past.loadMore} />
        </section>
      </div>
    </Page>
  )
}

/** "12 bag cement, 50 cu ft sand. Rain, no work" */
function summary(l: Log): string {
  const used = l.items.map((i) => `${qty(i.quantity)} ${unitName(i.unit)} ${itemName(i.item).toLowerCase()}`).join(', ')
  return [used, l.note].filter(Boolean).join('. ') || 'Nothing used'
}

function LogView({ log, why }: { log: Log | null; why?: string }) {
  return (
    <section className="panel stack" aria-label="Material used">
      {why && <p className="small muted">{why}</p>}
      {!log ? <p className="muted">Nothing logged for this day.</p> : (
        <>
          {log.items.length > 0 && (
            <ul className="list">
              {log.items.map((i) => (
                <li key={key(i)} className="item row"><span>{itemName(i.item)}</span><span className="num">{qty(i.quantity)} {unitName(i.unit)}</span></li>
              ))}
            </ul>
          )}
          {log.note && <p>{log.note}</p>}
          <p className="small muted">Last saved {day(log.updatedAt)}</p>
        </>
      )}
    </section>
  )
}

/** How much one tap of − or + changes: a bag at a time, sand and steel by 10, bricks by 100. */
function stepFor(unit: string): number {
  return unit === 'NOS' ? 100 : unit === 'CFT' || unit === 'KG' || unit === 'SQFT' || unit === 'RFT' ? 10 : 1
}

/**
 * One − / number / + stepper per item on site, with the stock left under it and a warning past it (from stock) plus anything already logged; "Something else" adds
 * a row. Empty boxes are left out when saving. Saving sends the whole day.
 */
function LogForm({ projectId, date, log, stock, extraItems, onSaved }: {
  projectId: number; date: string; log: Log | null; stock: Stock[]; extraItems: string[]; onSaved: () => void
}) {
  const left = new Map(stock.map((s) => [key(s), s.inStock]))
  const start = new Map<string, string>()
  for (const s of stock) start.set(key(s), '')
  for (const i of log?.items ?? []) start.set(key(i), String(i.quantity))
  const [amounts, setAmounts] = useState(start)
  const [note, setNote] = useState(log?.note ?? '')
  const [extra, setExtra] = useState({ item: '', unit: 'BAG' })
  const action = useAction()

  const set = (k: string, value: string) => setAmounts(new Map(amounts).set(k, value))
  const addRow = () => {
    if (!extra.item) return
    if (!amounts.has(key(extra))) set(key(extra), '')
    setExtra({ item: '', unit: 'BAG' })
  }

  const submit = (e: FormEvent) => {
    e.preventDefault()
    const items: UsedItem[] = [...amounts].filter(([, v]) => Number(v) > 0).map(([k, v]) => {
      const [item, unit] = k.split('|')
      return { item, unit, quantity: Number(v) }
    })
    void action.run(() => api.saveDailyLog(projectId, date, { items, note: note.trim() || undefined }), onSaved)
  }

  return (
    <form className="form panel" onSubmit={submit} aria-label="Material used">
      <p className="small muted">Fill in only what was used. Leave the rest at 0.</p>
      {[...amounts.keys()].map((k) => {
        const [item, unit] = k.split('|')
        const stockLeft = left.get(k)
        const value = Number(amounts.get(k)) || 0
        const step = stepFor(unit)
        const over = stockLeft !== undefined && value > Math.max(stockLeft, 0)
        return (
          <div key={k} className="log-row">
            <span>
              <strong style={{ fontWeight: 600, fontSize: 17 }}>{itemName(item)}</strong>
              {stockLeft !== undefined && (
                <span className={`small num${over || stockLeft < 0 ? ' waiting' : ' muted'}`}>
                  {over ? `More than in stock: only ${qty(stockLeft)} ${unitName(unit)} left` : `${qty(stockLeft)} ${unitName(unit)} left on site`}
                </span>
              )}
            </span>
            <span className="stepper">
              <button type="button" aria-label={`${itemName(item)}: ${step} ${unitName(unit)} less`} onClick={() => set(k, String(Math.max(0, value - step)))}><Icon name="minus" /></button>
              <span className="box">
                <input type="number" inputMode="decimal" min={0} step="any" value={amounts.get(k)} className={over ? 'over' : undefined}
                  aria-label={`${itemName(item)} used, in ${unitName(unit)}`} onChange={(e) => set(k, e.target.value)} />
                <span className="unit" aria-hidden="true">{unitName(unit)}</span>
              </span>
              <button type="button" aria-label={`${itemName(item)}: ${step} ${unitName(unit)} more`} onClick={() => set(k, String(value + step))}><Icon name="plus" /></button>
            </span>
          </div>
        )
      })}

      <details>
        <summary>Something else</summary>
        <div className="pair">
          <label>Item
            <select value={extra.item} onChange={(e) => setExtra({ ...extra, item: e.target.value })}>
              <option value="">Choose</option>
              {extraItems.map((it) => <option key={it} value={it}>{itemName(it)}</option>)}
            </select>
          </label>
          <label>Unit
            <select value={extra.unit} onChange={(e) => setExtra({ ...extra, unit: e.target.value })}>
              {units.map((u) => <option key={u} value={u}>{unitName(u)}</option>)}
            </select>
          </label>
        </div>
        <button className="btn secondary" type="button" style={{ marginTop: 8 }} disabled={!extra.item} onClick={addRow}>Add row</button>
      </details>

      <label>Note<span className="hint">Optional, e.g. “Plinth beam cast” or “Rain, no work”</span>
        <textarea maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} />
      </label>
      <button className="btn" type="submit" disabled={action.busy}>{log ? 'Save changes' : 'Save'}</button>
      {log && !action.busy && !action.error && <p className="small good" aria-live="polite">Saved {day(log.updatedAt)}.</p>}
      <ErrorText error={action.error} />
    </form>
  )
}
