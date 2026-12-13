/**
 * A supplier's sales on CT orders (opening balances left out), by category, item, site or month, for a date
 * range. "Quiet" lists categories that sold earlier but not in the last 30 days.
 */
import { api } from '../api'
import { setQuery, useLoad } from '../hooks'
import { rupees } from '../format'
import { Loading, Page } from '../ui'
import { Select } from '../shell'

const groups: [string, string][] = [['category', 'Category'], ['item', 'Item'], ['site', 'Site'], ['month', 'Month']]

export default function SupplierSales({ query }: { query: URLSearchParams }) {
  const groupBy = query.get('by') ?? 'category'
  const from = query.get('from') ?? ''
  const to = query.get('to') ?? ''
  const { data, error } = useLoad(() => api.sales({ groupBy, from: from || undefined, to: to || undefined }), `sales-${groupBy}-${from}-${to}`)
  return (
    <Page title="Sales" sub="Orders placed through CT. Old dues you entered as opening balances aren’t counted.">
      <section className="panel form" aria-label="Filters">
        <div className="pair">
          <label>Group by
            <Select value={groupBy} onChange={(v) => setQuery({ by: v })}>{groups.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</Select>
          </label>
          <span />
        </div>
        <div className="pair">
          <label>From<input type="date" value={from} onChange={(e) => setQuery({ from: e.target.value })} /></label>
          <label>To<input type="date" value={to} onChange={(e) => setQuery({ to: e.target.value })} /></label>
        </div>
      </section>
      {!data ? <Loading error={error} /> : (
        <>
          <dl className="figures num" style={{ margin: '16px 0' }}>
            <div><dt>Total ordered</dt><dd>{rupees(data.total)}</dd></div>
            <div><dt>Rows</dt><dd>{data.rows.length}</dd></div>
          </dl>
          {data.rows.length === 0 ? <p className="muted">No sales in this range.</p> : (
            <div className="table-wrap">
              <table className="table num">
                <thead><tr><th>{groups.find(([k]) => k === groupBy)?.[1]}</th><th className="num">Orders</th><th className="num">Ordered</th><th className="num">Delivered</th></tr></thead>
                <tbody>{data.rows.map((r) => (
                  <tr key={r.key}><td>{r.label}</td><td className="num">{r.orders}</td><td className="num">{rupees(r.ordered)}</td><td className="num">{rupees(r.delivered)}</td></tr>
                ))}</tbody>
              </table>
            </div>
          )}
          {data.quiet.length > 0 && <p className="small waiting" style={{ marginTop: 12 }}>Quiet lately (sold before, nothing in 30 days): {data.quiet.join(', ')}.</p>}
        </>
      )}
    </Page>
  )
}
