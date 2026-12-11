/**
 * Stock on site (order lines minus the daily log), a quick form for a truck that just arrived with no
 * order, then orders filtered and paged on the server, and a form to place one.
 */
import { useState, type FormEvent } from 'react'
import { api, type OrderStatus, type ProjectSupplier, type Role } from '../api'
import { go, here, useAction, useLoad, usePaged } from '../hooks'
import { FilterBar, MoreButton } from '../filters'
import { filterKey, listQuery, type FilterSpec } from '../listing'
import { itemName, orderStatusName, todayIso, unitName, units, qty, rupees } from '../format'
import { ErrorText, Loading, Page, ProjectTabs, StockTable } from '../ui'
import { canRecordDelivery, trucksToCheck } from '../rules'

const statuses: OrderStatus[] = ['PLACED', 'ACCEPTED', 'PARTLY_DELIVERED', 'DELIVERED', 'REJECTED', 'CANCELLED']

export default function Orders({ projectId, role, query, completed }: {
  projectId: number; role: Role; me: number; query: URLSearchParams; completed: boolean
}) {
  const { data, error } = useLoad(
    () => Promise.all([api.stock(projectId), api.suppliers(projectId).catch(() => [])]),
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
  const [stock, suppliers] = data
  const orders = list.items
  const canOrder = role !== 'VIEWER' && role !== 'SUPPLIER' && !completed

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Orders and stock"
      tabs={<ProjectTabs projectId={projectId} role={role} current="orders" />}>
      <section aria-labelledby="stock">
        <h2 id="stock">Stock</h2>
        <StockTable stock={stock} />
      </section>

      {completed && <p className="panel muted">This site is handed over. No new orders or trucks.</p>}
      {!completed && role !== 'SUPPLIER' && canRecordDelivery(role) && suppliers.length > 0 && <TruckArrived projectId={projectId} suppliers={suppliers} />}

      <section aria-labelledby="orders">
        <h2 id="orders">Orders</h2>
        <FilterBar spec={spec} query={query} noun="orders" total={list.total} loading={list.loading} />
        <ErrorText error={list.error} />
        {orders.length === 0 ? (list.loading ? null : <p className="muted" style={{ marginTop: 12 }}>No orders match.</p>) : (
          <ul className="list" style={{ marginTop: 12 }}>
            {orders.map((o) => {
              const unchecked = trucksToCheck(o).length > 0
              return (
                <li key={o.id}>
                  <a className="item" href={`#/p/${projectId}/orders/${o.id}`} style={{ justifyContent: 'space-between' }}>
                    <span>
                      <strong>Order {o.id}, {o.supplierName ?? o.supplierPhone}</strong>
                      <span className="small muted">{o.lines.map((l) => `${qty(l.quantity)} ${unitName(l.unit)} ${itemName(l.item).toLowerCase()}`).join(', ')}</span>
                      {unchecked && <span className="small waiting" style={{ display: 'block' }}>Delivery waiting for a check</span>}
                    </span>
                    <span className="small num" style={{ textAlign: 'right' }}>
                      {orderStatusName[o.status]}
                      {o.money?.balance ? <><br />Balance {rupees(o.money.balance)}</> : null}
                    </span>
                  </a>
                </li>
              )
            })}
          </ul>
        )}
        <MoreButton shown={orders.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
      </section>

      {canOrder && <PlaceOrder projectId={projectId} suppliers={suppliers} />}
    </Page>
  )
}

/**
 * A truck at the gate with no order placed before: who sent it, what and how much, where the phone is,
 * and the bill if it came along. Saves the order and the truck together, then opens the order.
 */
function TruckArrived({ projectId, suppliers }: { projectId: number; suppliers: ProjectSupplier[] }) {
  const [supplierId, setSupplierId] = useState<number | ''>('')
  const [item, setItem] = useState('')
  const [unit, setUnit] = useState('BAG')
  const [quantity, setQuantity] = useState('')
  const [rate, setRate] = useState('')
  const [withPlace, setWithPlace] = useState(true)
  const [billNo, setBillNo] = useState('')
  const [billAmount, setBillAmount] = useState('')
  const action = useAction()
  const items = suppliers.find((s) => s.supplierId === supplierId)?.items ?? []

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (supplierId === '') return
    void action.run(async () => {
      const place = withPlace ? await here() : undefined
      const order = await api.truckArrived(projectId, {
        supplierId, item, unit, rate: rate ? Number(rate) : undefined,
        delivery: {
          quantity: Number(quantity), deliveredOn: todayIso(), ...place,
          billNo: billNo.trim() || undefined, billAmount: billNo.trim() && billAmount ? Number(billAmount) : undefined,
        },
      })
      go(`/p/${projectId}/orders/${order.id}`)
    })
  }

  return (
    <details className="panel">
      <summary>A truck just arrived</summary>
      <form className="form" onSubmit={submit}>
        <p className="small muted">No order needed. This saves the order and the truck together.</p>
        <label>From
          <select required value={supplierId} onChange={(e) => { setSupplierId(e.target.value ? Number(e.target.value) : ''); setItem('') }}>
            <option value="">Choose the supplier</option>
            {suppliers.map((s) => <option key={s.supplierId} value={s.supplierId}>{s.name ?? s.phone}</option>)}
          </select>
        </label>
        <div className="pair">
          <label>Item
            <select required value={item} onChange={(e) => setItem(e.target.value)}>
              <option value="">Choose</option>
              {items.map((it) => <option key={it} value={it}>{itemName(it)}</option>)}
            </select>
          </label>
          <label>Unit
            <select value={unit} onChange={(e) => setUnit(e.target.value)}>
              {units.map((u) => <option key={u} value={u}>{unitName(u)}</option>)}
            </select>
          </label>
        </div>
        <div className="pair">
          <label>Quantity<input type="number" min={0} step="any" required value={quantity} onChange={(e) => setQuantity(e.target.value)} /></label>
          <label>Rate (₹)<span className="hint">Optional</span><input type="number" min={0} step="any" value={rate} onChange={(e) => setRate(e.target.value)} /></label>
        </div>
        <label className="check"><input type="checkbox" checked={withPlace} onChange={(e) => setWithPlace(e.target.checked)} /> Add where I am now<span className="hint">Proof the truck reached the site. Your phone may ask first.</span></label>
        <div className="pair">
          <label>Bill number<span className="hint">Optional</span><input maxLength={60} value={billNo} onChange={(e) => setBillNo(e.target.value)} /></label>
          <label>Bill amount (₹)<span className="hint">With GST</span><input type="number" min={0} step="any" disabled={!billNo.trim()} value={billAmount} onChange={(e) => setBillAmount(e.target.value)} /></label>
        </div>
        <button className="btn" type="submit" disabled={action.busy}>{action.busy ? 'Saving…' : 'Save truck'}</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

interface Line { item: string; unit: string; quantity: string; rate: string }

function PlaceOrder({ projectId, suppliers }: { projectId: number; suppliers: ProjectSupplier[] }) {
  const [supplierId, setSupplierId] = useState<number | ''>('')
  const [lines, setLines] = useState<Line[]>([{ item: '', unit: 'BAG', quantity: '', rate: '' }])
  const action = useAction()
  const items = suppliers.find((s) => s.supplierId === supplierId)?.items ?? []

  const setLine = (i: number, patch: Partial<Line>) => setLines(lines.map((l, j) => (j === i ? { ...l, ...patch } : l)))

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (supplierId === '') return
    void action.run(async () => {
      const order = await api.placeOrder(projectId, {
        supplierId,
        lines: lines.map((l) => ({ item: l.item, unit: l.unit, quantity: Number(l.quantity), rate: l.rate ? Number(l.rate) : undefined })),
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
          <select required value={supplierId} onChange={(e) => setSupplierId(e.target.value ? Number(e.target.value) : '')}>
            <option value="">Choose</option>
            {suppliers.map((s) => <option key={s.supplierId} value={s.supplierId}>{s.name ?? s.phone}</option>)}
          </select>
        </label>
        {lines.map((l, i) => (
          <fieldset key={i} className="form" style={{ border: '1px solid var(--slab)', borderRadius: 8, padding: 12, margin: 0 }}>
            <legend className="small muted">Item {i + 1}</legend>
            <div className="pair">
              <label>Item
                <select required value={l.item} onChange={(e) => setLine(i, { item: e.target.value })}>
                  <option value="">Choose</option>
                  {items.map((it) => <option key={it} value={it}>{itemName(it)}</option>)}
                </select>
              </label>
              <label>Unit
                <select value={l.unit} onChange={(e) => setLine(i, { unit: e.target.value })}>
                  {units.map((u) => <option key={u} value={u}>{unitName(u)}</option>)}
                </select>
              </label>
            </div>
            <div className="pair">
              <label>Quantity<input type="number" min={0} step="any" required value={l.quantity} onChange={(e) => setLine(i, { quantity: e.target.value })} /></label>
              <label>Rate (₹)<span className="hint">Optional</span><input type="number" min={0} step="any" value={l.rate} onChange={(e) => setLine(i, { rate: e.target.value })} /></label>
            </div>
          </fieldset>
        ))}
        <div className="btns">
          <button className="btn secondary" type="button" onClick={() => setLines([...lines, { item: '', unit: 'BAG', quantity: '', rate: '' }])}>Add another item</button>
          <button className="btn" type="submit" disabled={action.busy}>Place order</button>
        </div>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
