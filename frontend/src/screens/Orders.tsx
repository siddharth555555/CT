/**
 * Material: stock on site as bars with days left (delivered minus the daily log), "Truck arrived" for a truck
 * with no order, then orders filtered and paged on the server, and a form to place one.
 */
import { useState, type FormEvent } from 'react'
import { api, type OrderStatus, type ProjectSupplier, type Role } from '../api'
import { go, useAction, useLoad, usePaged } from '../hooks'
import { FilterBar, MoreButton } from '../filters'
import { filterKey, listQuery, type FilterSpec } from '../listing'
import { itemName, orderStatusName, unitName, units, qty, rupees, todayIso } from '../format'
import { ErrorText, Legend, Loading, Page, ProjectTabs, StockBars } from '../ui'
import { canRecordDelivery, perDayUse, trucksToCheck } from '../rules'
import { TruckButton } from '../truck'
import { Select } from '../shell'

const statuses: OrderStatus[] = ['PLACED', 'ACCEPTED', 'PARTLY_DELIVERED', 'DELIVERED', 'REJECTED', 'CANCELLED']

export default function Orders({ projectId, role, query, completed }: {
  projectId: number; role: Role; me: number; query: URLSearchParams; completed: boolean
}) {
  const { data, error } = useLoad(
    () => Promise.all([api.stock(projectId), api.suppliers(projectId).catch(() => []),
      api.dailyLogs(projectId, { size: 7 }).then((p) => p.items).catch(() => [])]),
    `orders-${projectId}`)
  const spec: FilterSpec = {
    search: 'Search order no., supplier or item',
    toggles: [{ key: 'unchecked', label: 'Needs a check' }],
    statuses: statuses.map((s) => ({ value: s, label: orderStatusName[s] })),
    selects: [{ key: 'supplierId', label: 'Supplier', options: (data?.[1] ?? []).map((s) => ({ value: String(s.supplierId), label: s.name ?? s.phone })) }],
    dates: 'Placed', sort: true,
  }
  const list = usePaged((page) => api.orders(projectId, { ...listQuery(spec, query), page }), `orders-${projectId}-${filterKey(spec, query)}`)

  if (!data) return <Loading error={error} />
  const [stock, suppliers, logs] = data
  const orders = list.items
  const canOrder = role !== 'VIEWER' && role !== 'SUPPLIER' && !completed
  const canTruck = !completed && canRecordDelivery(role)
  const truck = canTruck ? <TruckButton projectId={projectId} suppliers={suppliers} /> : undefined

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Orders and stock"
      tabs={<ProjectTabs projectId={projectId} role={role} current="orders" />} actions={truck}>
      {truck && <div className="phone-only" style={{ flexDirection: 'column' }}>{truck}</div>}
      {completed && <p className="panel muted">This site is handed over. No new orders or trucks.</p>}

      <div className="two">
        <section className="card" aria-labelledby="stock">
          <div className="head"><h2 id="stock">Stock on site</h2><span className="aside">Delivered minus used</span></div>
          <StockBars stock={stock} perDay={perDayUse(logs)} />
        </section>

        <section className="card" aria-labelledby="orders">
          <h2 id="orders">Orders and trucks</h2>
          <FilterBar spec={spec} query={query} noun="orders" total={list.total} loading={list.loading} />
          <ErrorText error={list.error} />
          {orders.length === 0 ? (list.loading ? null : <p className="muted">No orders match.</p>) : (
            <>
            <Legend items={[['amber', 'Truck to check'], ['good', 'Delivered'], ['empty', 'Waiting or under way']]} />
            <ul className="list">
              {orders.map((o) => {
                const unchecked = trucksToCheck(o).length > 0
                const tone = unchecked ? 'wait' : o.status === 'DELIVERED' ? 'good' : o.status === 'PARTLY_DELIVERED' || o.status === 'ACCEPTED' ? 'going' : ''
                return (
                  <li key={o.id}>
                    <a className="item" href={`#/p/${projectId}/orders/${o.id}`}>
                      <span aria-hidden="true" className={`dot ${tone}`} />
                      <span>
                        <strong>{o.lines.map((l) => `${itemName(l.item)}, ${qty(l.quantity)} ${unitName(l.unit)}`).join('; ')}</strong>
                        <span className="small muted">Order {o.id} · {o.supplierName ?? o.supplierPhone}{o.money?.balance ? ` · balance ${rupees(o.money.balance)}` : ''}</span>
                        <span><span className={`pill ${tone}`}>{unchecked ? 'Delivered, not checked' : orderStatusName[o.status]}</span></span>
                      </span>
                    </a>
                  </li>
                )
              })}
            </ul>
            </>
          )}
          <MoreButton shown={orders.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
        </section>
      </div>

      {canOrder && <PlaceOrder projectId={projectId} suppliers={suppliers} />}
    </Page>
  )
}


interface Line { item: string; unit: string; quantity: string; rate: string; itemName: string }

function PlaceOrder({ projectId, suppliers }: { projectId: number; suppliers: ProjectSupplier[] }) {
  const [supplierId, setSupplierId] = useState<number | ''>('')
  const [lines, setLines] = useState<Line[]>([{ item: '', unit: 'BAG', quantity: '', rate: '', itemName: '' }])
  const [expectedOn, setExpectedOn] = useState('')
  const action = useAction()
  const items = suppliers.find((s) => s.supplierId === supplierId)?.items ?? []

  const setLine = (i: number, patch: Partial<Line>) => setLines(lines.map((l, j) => (j === i ? { ...l, ...patch } : l)))

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (supplierId === '') return
    void action.run(async () => {
      const order = await api.placeOrder(projectId, {
        supplierId,
        expectedOn: expectedOn || undefined,
        lines: lines.map((l) => ({ item: l.item, unit: l.unit, quantity: Number(l.quantity), rate: l.rate ? Number(l.rate) : undefined, itemName: l.itemName.trim() || undefined })),
      })
      go(`/p/${projectId}/orders/${order.id}`)
    })
  }

  if (suppliers.length === 0) return <p className="muted">Add a supplier on the Overview tab to place an order.</p>
  return (
    <details className="panel">
      <summary>Place an order</summary>
      <form className="form" onSubmit={submit}>
        <label>Supplier
          <Select required value={supplierId} onChange={(v) => setSupplierId(v ? Number(v) : '')}>
            <option value="">Choose</option>
            {suppliers.map((s) => <option key={s.supplierId} value={s.supplierId}>{s.name ?? s.phone}</option>)}
          </Select>
        </label>
        <label>Needed by<span className="hint">Optional</span><input type="date" min={todayIso()} value={expectedOn} onChange={(e) => setExpectedOn(e.target.value)} /></label>
        {lines.map((l, i) => (
          <fieldset key={i} className="form" style={{ border: '1px solid var(--line)', borderRadius: 8, padding: 12, margin: 0 }}>
            <legend className="small muted">Item {i + 1}</legend>
            <div className="pair">
              <label>Item
                <Select required value={l.item} onChange={(v) => setLine(i, { item: v })}>
                  <option value="">Choose</option>
                  {items.map((it) => <option key={it} value={it}>{itemName(it)}</option>)}
                </Select>
              </label>
              <label>Unit
                <Select value={l.unit} onChange={(v) => setLine(i, { unit: v })}>
                  {units.map((u) => <option key={u} value={u}>{unitName(u)}</option>)}
                </Select>
              </label>
            </div>
            <div className="pair">
              <label>Quantity<input type="number" min={0} step="any" required value={l.quantity} onChange={(e) => setLine(i, { quantity: e.target.value })} /></label>
              <label>Rate (₹)<span className="hint">Optional</span><input type="number" min={0} step="any" value={l.rate} onChange={(e) => setLine(i, { rate: e.target.value })} /></label>
            </div>
            <label>Exact name<span className="hint">Optional, like "UltraTech PPC 53 grade"</span><input maxLength={120} value={l.itemName} onChange={(e) => setLine(i, { itemName: e.target.value })} /></label>
          </fieldset>
        ))}
        <div className="btns">
          <button className="btn secondary" type="button" onClick={() => setLines([...lines, { item: '', unit: 'BAG', quantity: '', rate: '', itemName: '' }])}>Add another item</button>
          <button className="btn" type="submit" disabled={action.busy}>Place order</button>
        </div>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
