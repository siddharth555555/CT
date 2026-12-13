/** A shared dealer statement: opens from its link without logging in, until the link expires. Printable. */
import { api } from '../api'
import { useLoad } from '../hooks'
import { day, orderStatusName, payLine, paymentStateName, rupees } from '../format'
import { Loading } from '../ui'
import { Logo } from '../shell'
import { Totals } from './SupplierPayments'

export default function Statement({ token }: { token: string }) {
  const { data: s, error } = useLoad(() => api.statement(token), `statement-${token}`)
  if (!s) return <Loading error={error} />
  return (
    <div className="page" style={{ maxWidth: 900, margin: '0 auto' }}>
      <main>
        <div className="row" style={{ alignItems: 'center', marginBottom: 12 }}>
          <span className="row" style={{ gap: 10, alignItems: 'center' }}><Logo size={36} /><strong>Construction Tracker</strong></span>
          <button type="button" className="btn secondary small-btn no-print" onClick={() => window.print()}>Print</button>
        </div>
        <h1>Statement: {s.dealerName}</h1>
        <p className="small muted">Made {day(s.madeAt)}. This link works until {day(s.expiresAt)}. Paid counts only what the dealer confirmed.</p>
        <Totals totals={s.totals} />
        <div className="table-wrap">
          <table className="table num">
            <thead><tr><th>Order</th><th>Site</th><th>Items</th><th className="num">Delivered</th><th className="num">Paid</th><th className="num">Due</th></tr></thead>
            <tbody>
              {s.orders.map((o) => (
                <tr key={o.orderId}>
                  <td>{o.opening ? 'Old dues' : `${o.orderId}, ${day(o.placedAt)}`}<br /><span className="small muted">{o.opening ? '' : orderStatusName[o.status]}</span></td>
                  <td>{o.projectName}</td>
                  <td>{o.items}{o.payments.length > 0 && <ul className="small muted" style={{ margin: '4px 0 0', paddingLeft: 16 }}>
                    {o.payments.map((p) => <li key={p.id}>{rupees(p.amount)}: {payLine(p)} ({paymentStateName[p.state].toLowerCase()})</li>)}</ul>}</td>
                  <td className="num">{rupees(o.totals.delivered)}</td><td className="num">{rupees(o.totals.paid)}</td><td className="num">{rupees(o.totals.due)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </main>
    </div>
  )
}
