/**
 * A supplier's view: only their own orders across the sites they supply, and the site names.
 * Suppliers have no VIEW_PROJECT, so nothing else about a project is loaded here.
 */
import { api } from '../api'
import { useLoad } from '../hooks'
import { FilterBar } from '../filters'
import { filterKey, listQuery, type FilterSpec } from '../listing'
import { itemName, orderStatusName, unitName, qty, rupees } from '../format'
import { Loading, Page } from '../ui'
import { trucksToCheck } from '../rules'

/** Search and dates are sent to each site's order list; the site choice is applied here. */
const serverSpec: FilterSpec = { search: 'Search order no. or item', dates: 'Placed', sort: true }

export default function SupplierHome({ query }: { query: URLSearchParams }) {
  const { data, error } = useLoad(async () => {
    const me = await api.mySupplier()
    const perSite = await Promise.all(me.projects.map(async (p) =>
      (await api.orders(p.id, { ...listQuery(serverSpec, query), size: 200 })).items.map((o) => ({ site: p, order: o }))))
    return { me, orders: perSite.flat() }
  }, `supplier-${filterKey(serverSpec, query)}`)

  if (!data) return <Loading error={error} />
  const { me } = data
  const spec: FilterSpec = { ...serverSpec, selects: [{ key: 'site', label: 'Site', options: me.projects.map((p) => ({ value: String(p.id), label: p.name })) }] }
  const orders = data.orders.filter((x) => !query.get('site') || String(x.site.id) === query.get('site'))
  const fresh = orders.filter((x) => x.order.status === 'PLACED')
  const open = orders.filter((x) => x.order.status === 'ACCEPTED' || x.order.status === 'PARTLY_DELIVERED')
  const past = orders.filter((x) => !fresh.includes(x) && !open.includes(x))

  const group = (title: string, items: typeof orders, empty: string) => (
    <section aria-label={title}>
      <h2>{title}</h2>
      {items.length === 0 ? <p className="muted">{empty}</p> : (
        <ul className="list">
          {items.map(({ site, order: o }) => (
            <li key={o.id}>
              <a className="item" href={`#/p/${site.id}/orders/${o.id}`} style={{ justifyContent: 'space-between' }}>
                <span>
                  <strong>Order {o.id}, {site.name}</strong>
                  <span className="small muted num">{o.lines.map((l) => `${qty(l.deliveredQty)} of ${qty(l.quantity)} ${unitName(l.unit)} ${itemName(l.item).toLowerCase()}`).join(', ')}</span>
                  {trucksToCheck(o).length > 0 && <span className="small waiting" style={{ display: 'block' }}>Site hasn’t checked {trucksToCheck(o).length === 1 ? 'a truck' : `${trucksToCheck(o).length} trucks`} yet</span>}
                  {o.lines.some((l) => l.deliveryStatus === 'DISPUTED') && <span className="small waiting" style={{ display: 'block' }}>Site disputed a truck: open the order to fix the count</span>}
                </span>
                <span className="small num" style={{ textAlign: 'right' }}>
                  {o.status === 'PLACED' ? 'Needs your answer' : orderStatusName[o.status]}
                  {o.money?.balance ? <><br />Balance {rupees(o.money.balance)}</> : null}
                </span>
              </a>
            </li>
          ))}
        </ul>
      )}
    </section>
  )

  return (
    <Page back={{ href: '#/', label: 'Your sites' }} title="Your orders"
      sub={`${me.name ?? me.phone}. You supply to ${me.projects.length} ${me.projects.length === 1 ? 'site' : 'sites'} and see only your own orders and payments.`}>
      <FilterBar spec={spec} query={query} noun="orders" total={orders.length} />
      {group('New', fresh, 'No new orders.')}
      {group('In progress', open, 'Nothing to deliver right now.')}
      {past.length > 0 && group('Finished', past, '')}
      <section aria-labelledby="items">
        <h2 id="items">What you supply</h2>
        <ul className="chips">{me.items.map((i) => <li key={i}>{itemName(i)}</li>)}</ul>
      </section>
      <section aria-labelledby="sites">
        <h2 id="sites">Sites</h2>
        <ul className="list">{me.projects.map((p) => <li key={p.id} style={{ padding: '12px 0' }}>{p.name}</li>)}</ul>
      </section>
    </Page>
  )
}
