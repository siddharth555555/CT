/** Stock on site (from order lines) and every order, newest first, with a form to place one. */
import { useState, type FormEvent } from 'react'
import { api, type ProjectSupplier, type Role } from '../api'
import { go, useAction, useLoad } from '../hooks'
import { itemName, orderStatusName, unitName, units, qty, rupees } from '../format'
import { ErrorText, Loading, Page, ProjectTabs } from '../ui'

export default function Orders({ projectId, role }: { projectId: number; role: Role; me: number }) {
  const { data, error } = useLoad(
    () => Promise.all([api.stock(projectId), api.orders(projectId), api.suppliers(projectId).catch(() => [])]),
    `orders-${projectId}`)

  if (!data) return <Loading error={error} />
  const [stock, orders, suppliers] = data
  const canOrder = role !== 'VIEWER' && role !== 'SUPPLIER'

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Orders and stock"
      tabs={<ProjectTabs projectId={projectId} current="orders" />}>
      <section aria-labelledby="stock">
        <h2 id="stock">Stock</h2>
        {stock.length === 0 ? <p className="muted">Nothing ordered yet.</p> : (
          <div className="table-box">
            <table className="t num">
              <thead><tr><th scope="col">Item</th><th scope="col" className="r">Ordered</th><th scope="col" className="r">Delivered</th><th scope="col" className="r">Checked</th></tr></thead>
              <tbody>
                {stock.map((s) => (
                  <tr key={`${s.item}-${s.unit}`}><td>{itemName(s.item)}</td><td className="r">{qty(s.ordered)} {unitName(s.unit)}</td><td className="r">{qty(s.delivered)}</td><td className="r">{qty(s.confirmed)}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section aria-labelledby="orders">
        <h2 id="orders">Orders</h2>
        {orders.length === 0 ? <p className="muted">No orders yet.</p> : (
          <ul className="list">
            {orders.map((o) => {
              const unchecked = o.lines.some((l) => l.deliveryStatus === 'RECORDED')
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
      </section>

      {canOrder && <PlaceOrder projectId={projectId} suppliers={suppliers} />}
    </Page>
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
