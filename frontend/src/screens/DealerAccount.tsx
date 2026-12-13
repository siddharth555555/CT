/**
 * One dealer's account across your sites: every order with what was delivered, paid and is still due;
 * pay one lump sum that CT splits over the oldest orders first; enter old dues from before CT (opening
 * balance); and share a statement link that opens without login for 30 days.
 */
import { useState, type FormEvent } from 'react'
import { api, type DealerAccount as Account, type Home } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, orderStatusName, payLine, paymentModes, paymentStateName, rupees, todayIso } from '../format'
import { ConfirmButton, ErrorText, Loading, Page } from '../ui'
import { Select, Sheet } from '../shell'
import { Totals } from './SupplierPayments'

export default function DealerAccount({ supplierId, home }: { supplierId: number; home: Home }) {
  const { data: a, error, reload } = useLoad(() => api.dealer(supplierId), `dealer-${supplierId}`)
  const [sheet, setSheet] = useState<'lump' | 'opening' | null>(null)
  const [link, setLink] = useState<{ url: string; expiresAt: string }>()
  const action = useAction()

  if (!a) return <Loading error={error} />
  const payable = a.orders.reduce((s, o) => s + o.payable, 0)
  const share = () => void action.run(async () => {
    const res = await api.shareStatement(supplierId)
    setLink({ url: `${window.location.origin}/${res.path}`, expiresAt: res.expiresAt })
  })
  return (
    <Page back={{ href: '#/dealers', label: 'Dealer accounts' }} title={a.name} sub={<a href={`tel:${a.phone}`}>{a.phone}</a>}>
      <Totals totals={a.totals} />
      <div className="btns">
        <button type="button" className="btn" disabled={payable <= 0} onClick={() => setSheet('lump')}>Pay a lump sum</button>
        <button type="button" className="btn secondary" disabled={action.busy} onClick={share}>Share statement</button>
        <button type="button" className="btn quiet" onClick={() => setSheet('opening')}>Add old dues</button>
      </div>
      <ErrorText error={action.error} />
      {link && (
        <section className="panel stack" role="status">
          <p className="small">Anyone with this link can see this statement until {day(link.expiresAt)}. Send it only to the dealer.</p>
          <input readOnly value={link.url} onFocus={(e) => e.target.select()} aria-label="Statement link" />
          <div className="btns">
            <button type="button" className="btn" onClick={() => void navigator.clipboard?.writeText(link.url)}>Copy link</button>
            <a className="btn secondary" href={link.url.replace(window.location.origin + '/', '')} target="_blank" rel="noreferrer">Open it</a>
          </div>
        </section>
      )}
      <Orders a={a} />
      <Sheet open={sheet === 'lump'} title={`Pay ${a.name}`} onClose={() => setSheet(null)}>
        <LumpSum a={a} payable={payable} onDone={() => { setSheet(null); reload() }} />
      </Sheet>
      <Sheet open={sheet === 'opening'} title="Old dues from before CT" onClose={() => setSheet(null)}>
        <Opening supplierId={supplierId} home={home} onDone={() => { setSheet(null); reload() }} />
      </Sheet>
    </Page>
  )
}

function Orders({ a }: { a: Account }) {
  return (
    <section aria-labelledby="orders">
      <h2 id="orders">Orders</h2>
      <ul className="list">
        {a.orders.map((o) => (
          <li key={o.orderId} style={{ padding: '12px 0' }} className="stack">
            <div className="row num">
              <span>
                <strong>{o.opening ? 'Old dues' : <a href={`#/p/${o.projectId}/orders/${o.orderId}`}>Order {o.orderId}</a>}</strong>{' '}
                <span className="small muted">{o.projectName}, {day(o.placedAt)}. {o.opening ? '' : `${orderStatusName[o.status]}. `}{o.items}</span>
              </span>
              <strong className={o.totals.due > 0 ? 'waiting' : 'good'}>{o.totals.due > 0 ? `Due ${rupees(o.totals.due)}` : 'Settled'}</strong>
            </div>
            <p className="small num">Delivered {rupees(o.totals.delivered)}, paid {rupees(o.totals.paid)}{o.totals.pending ? `, waiting ${rupees(o.totals.pending)}` : ''}.</p>
            {o.payments.length > 0 && (
              <ul className="small" style={{ margin: 0, paddingLeft: 18 }}>
                {o.payments.map((p) => (
                  <li key={p.id}>{rupees(p.amount)}: {payLine(p)}. <span className={p.state === 'CONFIRMED' ? 'good' : 'waiting'}>{paymentStateName[p.state]}</span></li>
                ))}
              </ul>
            )}
          </li>
        ))}
      </ul>
    </section>
  )
}

/** One amount split over the oldest unpaid orders first; each part waits for the dealer to confirm. */
function LumpSum({ a, payable, onDone }: { a: Account; payable: number; onDone: () => void }) {
  const [amount, setAmount] = useState(String(payable))
  const [mode, setMode] = useState(paymentModes[0][0])
  const [on, setOn] = useState(todayIso())
  const [reference, setReference] = useState('')
  const [result, setResult] = useState<string>()
  const action = useAction()
  const send = () => void action.run(async () => {
    const res = await api.lumpSum(a.supplierId, { amount: Number(amount), mode, paidOn: on, reference: reference.trim() || undefined })
    setResult(`Split over ${res.parts.length} ${res.parts.length === 1 ? 'order' : 'orders'}: ${res.parts.map((p) => `order ${p.orderId} ${rupees(p.amount)}`).join(', ')}. ${a.name} will be asked to confirm.`)
  })
  if (result) return <div className="form"><p className="good" role="status">{result}</p><button type="button" className="btn" onClick={onDone}>Done</button></div>
  return (
    <form className="form" onSubmit={(e: FormEvent) => e.preventDefault()}>
      <p className="small muted">CT puts it on the oldest orders first. You can pay up to {rupees(payable)} now; amounts waiting for the dealer to confirm are left out.</p>
      <div className="pair">
        <label>Amount (₹)<input type="number" min={1} max={payable} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
        <label>Paid by<Select value={mode} onChange={setMode}>{paymentModes.map(([c, l]) => <option key={c} value={c}>{l}</option>)}</Select></label>
      </div>
      <div className="pair">
        <label>Date<input type="date" required max={todayIso()} value={on} onChange={(e) => setOn(e.target.value)} /></label>
        <label>Reference<span className="hint">UPI or cheque no.</span><input maxLength={100} value={reference} onChange={(e) => setReference(e.target.value)} /></label>
      </div>
      <ConfirmButton label="Save payment" question={`Record ${rupees(Number(amount) || 0)} paid to ${a.name}?`} yes="Yes, record it"
        detail="It counts as paid once the dealer confirms it reached them." busy={action.busy} onYes={send} />
      <ErrorText error={action.error} />
    </form>
  )
}

/** Money owed to this dealer from before CT, on one site, so the account starts right. */
function Opening({ supplierId, home, onDone }: { supplierId: number; home: Home; onDone: () => void }) {
  const sites = home.sites.filter((s) => s.side)
  const [site, setSite] = useState(sites[0] ? String(sites[0].id) : '')
  const [amount, setAmount] = useState('')
  const [note, setNote] = useState('')
  const action = useAction()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.openingBalance(Number(site), supplierId, { amount: Number(amount), note: note.trim() || undefined }), onDone)
  }
  return (
    <form className="form" onSubmit={submit}>
      <p className="small muted">For dues from before you used CT. It shows as old dues, not as an order, and isn’t counted in stock or sales.</p>
      <label>Site<Select required value={site} onChange={setSite}>{sites.map((s) => <option key={s.id} value={String(s.id)}>{s.name}</option>)}</Select></label>
      <label>Amount owed (₹)<input type="number" min={1} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
      <label>Note<span className="hint">Optional, e.g. from the old khata</span><input maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} /></label>
      <button className="btn" type="submit" disabled={action.busy}>Add old dues</button>
      <ErrorText error={action.error} />
    </form>
  )
}
