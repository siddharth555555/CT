/**
 * A supplier's money across all sites: what's due, what sites say they paid and wait for your answer, and
 * the per-site tally. A payment counts as paid only after you say you got it; "Didn't get it" tells the
 * site to check.
 */
import { api, type DealerTotals, type PaymentState } from '../api'
import { useAction, useLoad, useShell } from '../hooks'
import { payLine, paymentStateName, rupees } from '../format'
import { ConfirmButton, ErrorText, Loading, Page } from '../ui'

const views: [PaymentState, string][] = [['PENDING', 'Waiting for you'], ['NOT_RECEIVED', 'You said not received'], ['CONFIRMED', 'Confirmed']]

export default function SupplierPayments({ query }: { query: URLSearchParams }) {
  const shell = useShell()
  const state = (query.get('view') as PaymentState | null) ?? 'PENDING'
  const tally = useLoad(api.supplierTally, 'tally')
  const rows = useLoad(() => api.supplierPayments(state), `sup-pay-${state}`)
  const action = useAction()
  const after = () => { tally.reload(); rows.reload(); shell?.reloadHome() }

  if (!tally.data) return <Loading error={tally.error} />
  const t = tally.data
  return (
    <Page title="Payments" sub={t.waiting ? `${t.waiting} ${t.waiting === 1 ? 'payment waits' : 'payments wait'} for your answer.` : 'Nothing waits for your answer.'}>
      <Totals totals={t.totals} />
      <ul className="switch" aria-label="Show">
        {views.map(([v, label]) => <li key={v}><a href={`#/supplier/payments?view=${v}`} aria-current={v === state ? 'page' : undefined}>{label}</a></li>)}
      </ul>
      <ErrorText error={action.error} />
      {!rows.data ? <Loading error={rows.error} /> : rows.data.length === 0 ? <p className="muted">None.</p> : (
        <ul className="list">
          {rows.data.flatMap((r) => r.payments.filter((p) => p.state === state).map((p) => (
            <li key={p.id} style={{ padding: '12px 0' }} className="stack">
              <div className="row num">
                <span><strong>{rupees(p.amount)}</strong> <span className="small muted">from {r.projectName}, order <a href={`#/p/${r.projectId}/orders/${r.orderId}`}>{r.orderId}</a></span></span>
                <span className={p.state === 'CONFIRMED' ? 'pill good' : 'pill wait'}>{paymentStateName[p.state]}</span>
              </div>
              <p className="small muted">{payLine(p)}</p>
              {p.state !== 'CONFIRMED' && (
                <div className="btns">
                  <ConfirmButton label="I got it" question={`Did ${rupees(p.amount)} reach you?`} yes="Yes, I got it" busy={action.busy}
                    detail={`Once you confirm, ${r.projectName} sees it as paid and you can’t take it back.`}
                    onYes={() => void action.run(() => api.answerPayment(r.projectId, p.id, true), after)} />
                  {p.state === 'PENDING' && (
                    <ConfirmButton className="btn secondary" label="Didn’t get it" question="Tell the site it didn’t arrive?" yes="It didn’t arrive"
                      detail="The site sees a warning to check the transfer. You can still confirm later if it arrives." busy={action.busy}
                      onYes={() => void action.run(() => api.answerPayment(r.projectId, p.id, false), after)} />
                  )}
                </div>
              )}
            </li>
          )))}
        </ul>
      )}
      <section aria-labelledby="by-site">
        <h2 id="by-site">By site</h2>
        <ul className="list">
          {t.sites.map((s) => (
            <li key={s.projectId} className="item row num">
              <span><strong>{s.projectName}</strong><span className="small muted">{s.orders} {s.orders === 1 ? 'order' : 'orders'}. Delivered {rupees(s.totals.delivered)}, paid {rupees(s.totals.paid)}.</span></span>
              <strong className={s.totals.due > 0 ? 'waiting' : 'good'}>{s.totals.due > 0 ? `Due ${rupees(s.totals.due)}` : 'Settled'}</strong>
            </li>
          ))}
        </ul>
      </section>
    </Page>
  )
}

/** Ordered, delivered, paid (confirmed), waiting and due, as big figures. */
export function Totals({ totals }: { totals: DealerTotals }) {
  return (
    <dl className="figures num" style={{ marginBottom: 16 }}>
      <div><dt>Delivered</dt><dd>{rupees(totals.delivered)}</dd></div>
      <div><dt>Paid (confirmed)</dt><dd className="good">{rupees(totals.paid)}</dd></div>
      <div><dt>Waiting to confirm</dt><dd>{rupees(totals.pending)}</dd></div>
      <div><dt>Still due</dt><dd className={totals.due > 0 ? 'waiting' : undefined}>{rupees(totals.due)}</dd></div>
    </dl>
  )
}
