/** Dealer accounts: one line per dealer across all your sites, with what's still due. */
import { api } from '../api'
import { useLoad } from '../hooks'
import { rupees } from '../format'
import { Loading, Page } from '../ui'

export default function Dealers() {
  const { data, error } = useLoad(api.dealers, 'dealers')
  if (!data) return <Loading error={error} />
  const due = data.reduce((a, d) => a + d.totals.due, 0)
  return (
    <Page title="Dealer accounts" sub={data.length ? `${data.length} ${data.length === 1 ? 'dealer' : 'dealers'}. ${rupees(due)} still due in all.` : undefined}>
      {data.length === 0 ? <p className="muted">No dealers yet. Add one to a site, or find one in Find suppliers.</p> : (
        <ul className="list">
          {data.map((d) => (
            <li key={d.supplierId}>
              <a className="item num" href={`#/dealers/${d.supplierId}`}>
                <span>
                  <strong>{d.name}</strong>
                  <span className="small muted">{d.sites.join(', ')}. {d.orders} {d.orders === 1 ? 'order' : 'orders'}. Paid {rupees(d.totals.paid)}{d.totals.pending ? `, ${rupees(d.totals.pending)} waiting for them to confirm` : ''}.</span>
                </span>
                <strong className={d.totals.due > 0 ? 'waiting' : 'good'}>{d.totals.due > 0 ? rupees(d.totals.due) : 'Settled'}</strong>
              </a>
            </li>
          ))}
        </ul>
      )}
    </Page>
  )
}
