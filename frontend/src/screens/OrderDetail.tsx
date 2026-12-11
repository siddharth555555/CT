/**
 * One order, seen by the site team or by its supplier. Per line: delivered amount, bill, the
 * check (confirm or dispute), and photo proof of the delivery and the bill. The supplier accepts or turns down a new order and records deliveries;
 * the site team checks deliveries and records payments.
 */
import { useState, type FormEvent } from 'react'
import { api, type Order, type OrderLine, type PaymentKind, type Role } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, deliveryName, itemName, unitName, modeName, orderStatusName, paymentModes, paymentStatusName, qty, rupees, todayIso } from '../format'
import { ErrorText, Loading, Page, ProjectTabs } from '../ui'
import { Attachments } from '../attachments'
import { orderFilesOpen } from '../rules'

export default function OrderDetail({ projectId, role, me, orderId }: { projectId: number; role: Role; me: number; orderId: number }) {
  const { data: order, error, reload } = useLoad(() => api.order(projectId, orderId), `order-${projectId}-${orderId}`)
  const action = useAction()

  if (!order) return <Loading error={error} />
  const supplier = role === 'SUPPLIER'
  const open = order.status === 'ACCEPTED' || order.status === 'PARTLY_DELIVERED'
  const act = (fn: () => Promise<unknown>) => void action.run(fn, reload)

  return (
    <Page
      back={supplier ? { href: '#/supplier', label: 'Your orders' } : { href: `#/p/${projectId}/orders`, label: 'Orders' }}
      title={`Order ${order.id}`}
      sub={`${order.supplierName ?? order.supplierPhone}. Placed ${day(order.placedAt)}. ${orderStatusName[order.status]}.`}
      tabs={supplier ? undefined : <ProjectTabs projectId={projectId} current="orders" />}
    >
      {order.status === 'PLACED' && (
        <section className="panel callout stack">
          <p>{supplier ? 'A new order for you. Can you supply it?' : 'Waiting for the supplier to accept.'}</p>
          <div className="btns">
            {supplier && <>
              <button className="btn" type="button" disabled={action.busy} onClick={() => act(() => api.orderAction(projectId, order.id, 'accept'))}>Accept order</button>
              <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.orderAction(projectId, order.id, 'reject'))}>Can’t supply</button>
            </>}
            {/* An owner answers for a supplier who isn't on the app (contact only); the backend checks. */}
            {role === 'OWNER' && <>
              <button className="btn quiet" type="button" disabled={action.busy} onClick={() => act(() => api.orderAction(projectId, order.id, 'accept'))}>Accept for supplier</button>
              <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.orderAction(projectId, order.id, 'cancel'))}>Cancel order</button>
            </>}
          </div>
        </section>
      )}
      <ErrorText error={action.error} />

      <section aria-labelledby="lines">
        <h2 id="lines">Items</h2>
        <ul className="list">
          {order.lines.map((l) => (
            <li key={l.id} style={{ padding: '14px 0' }} className="stack">
              <div className="row"><h3>{itemName(l.item)}</h3><span className="num">{l.amount != null ? rupees(l.amount) : ''}</span></div>
              <p className="num small">{qty(l.deliveredQty)} of {qty(l.quantity)} {unitName(l.unit)} delivered{l.rate != null ? ` at ${rupees(l.rate)} each` : ''}.
                {l.billNo ? ` Bill ${l.billNo}${l.billDate ? `, ${day(l.billDate)}` : ''}.` : ''}</p>
              <p className={`small ${l.deliveryStatus === 'RECORDED' || l.deliveryStatus === 'DISPUTED' ? 'waiting' : l.deliveryStatus === 'CONFIRMED' ? 'good' : 'muted'}`}>
                {deliveryName[l.deliveryStatus]}{l.deliveredOn ? `, last on ${day(l.deliveredOn)}` : ''}
              </p>
              {l.deliveryStatus === 'RECORDED' && !supplier && role !== 'VIEWER' && (
                <div className="btns">
                  <button className="btn" type="button" disabled={action.busy} onClick={() => act(() => api.checkDelivery(projectId, order.id, l.id, true))}>Count is right</button>
                  <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.checkDelivery(projectId, order.id, l.id, false))}>Dispute</button>
                </div>
              )}
              {l.deliveredQty > 0 && <>
                <Attachments projectId={projectId} me={me} title="Delivery photos" after={reload}
                  files={l.attachments.filter((a) => a.purpose === 'DELIVERY')}
                  open={orderFilesOpen(role, order, l, 'DELIVERY')} hint="Truck, bags or challan, as it arrived."
                  add={(file, name) => api.addLineFile(projectId, order.id, l.id, 'DELIVERY', file, name)} />
                <Attachments projectId={projectId} me={me} title="Bill" after={reload}
                  files={l.attachments.filter((a) => a.purpose === 'BILL')}
                  open={orderFilesOpen(role, order, l, 'BILL')} hint="Photo or PDF of the dealer’s bill."
                  add={(file, name) => api.addLineFile(projectId, order.id, l.id, 'BILL', file, name)} />
              </>}
              {open && role !== 'VIEWER' && l.deliveredQty < l.quantity && <Delivery projectId={projectId} order={order} line={l} onSaved={reload} />}
            </li>
          ))}
        </ul>
      </section>

      {order.money && (
        <section aria-labelledby="money">
          <h2 id="money">Money</h2>
          <dl className="figures num">
            <div><dt>Order total</dt><dd>{rupees(order.money.total) || 'No rates'}</dd></div>
            <div><dt>Paid</dt><dd>{rupees(order.money.paid)}</dd></div>
            <div><dt>Balance</dt><dd>{rupees(order.money.balance)}</dd></div>
            <div><dt>Status</dt><dd style={{ fontSize: 18 }}>{paymentStatusName[order.money.status]}</dd></div>
          </dl>
          {order.payments && order.payments.length > 0 && (
            <ul className="list" style={{ marginTop: 12 }}>
              {order.payments.map((p) => (
                <li key={p.id} className="item row num"><span>{day(p.paidOn)}, {modeName(p.mode)}{p.reference ? `, ${p.reference}` : ''}</span><strong>{rupees(p.amount)}</strong></li>
              ))}
            </ul>
          )}
          {!supplier && role !== 'VIEWER' && order.money.status !== 'PAID' && order.status !== 'REJECTED' && order.status !== 'CANCELLED' && (
            <RecordPayment projectId={projectId} order={order} onSaved={reload} />
          )}
        </section>
      )}
    </Page>
  )
}

/** Records a truck unloading for one line, with the bill if it came with one. */
function Delivery({ projectId, order, line, onSaved }: { projectId: number; order: Order; line: OrderLine; onSaved: () => void }) {
  const [quantity, setQuantity] = useState(String(line.quantity - line.deliveredQty))
  const [on, setOn] = useState(todayIso())
  const [billNo, setBillNo] = useState('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.recordDelivery(projectId, order.id, line.id, { quantity: Number(quantity), deliveredOn: on, billNo: billNo.trim() || undefined }), onSaved)
  }

  return (
    <details>
      <summary>Record a delivery</summary>
      <form className="form" onSubmit={submit}>
        <div className="pair">
          <label>Quantity ({unitName(line.unit)})<input type="number" min={0} step="any" required value={quantity} onChange={(e) => setQuantity(e.target.value)} /></label>
          <label>Date<input type="date" required max={todayIso()} value={on} onChange={(e) => setOn(e.target.value)} /></label>
        </div>
        <label>Bill number<span className="hint">Optional</span><input maxLength={60} value={billNo} onChange={(e) => setBillNo(e.target.value)} /></label>
        <button className="btn" type="submit" disabled={action.busy}>Save delivery</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

/** Records money paid against this order: advance before delivery, part or final after. */
function RecordPayment({ projectId, order, onSaved }: { projectId: number; order: Order; onSaved: () => void }) {
  const delivered = order.lines.some((l) => l.deliveredQty > 0)
  const [amount, setAmount] = useState(order.money?.balance ? String(order.money.balance) : '')
  const [mode, setMode] = useState(paymentModes[0][0])
  const [on, setOn] = useState(todayIso())
  const [reference, setReference] = useState('')
  const action = useAction()
  const kind: PaymentKind = !delivered ? 'ADVANCE' : Number(amount) >= (order.money?.balance ?? Infinity) ? 'FINAL' : 'PART'

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.recordPayment(projectId, { orderId: order.id, amount: Number(amount), mode, kind, paidOn: on, reference: reference.trim() || undefined }), onSaved)
  }

  return (
    <details style={{ marginTop: 12 }}>
      <summary>Record a payment</summary>
      <form className="form" onSubmit={submit}>
        <div className="pair">
          <label>Amount (₹)<input type="number" min={1} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
          <label>Paid by
            <select value={mode} onChange={(e) => setMode(e.target.value)}>{paymentModes.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</select>
          </label>
        </div>
        <div className="pair">
          <label>Date<input type="date" required max={todayIso()} value={on} onChange={(e) => setOn(e.target.value)} /></label>
          <label>Reference<span className="hint">UPI or cheque no.</span><input maxLength={100} value={reference} onChange={(e) => setReference(e.target.value)} /></label>
        </div>
        <p className="small muted">Saved as {kind === 'ADVANCE' ? 'an advance' : kind === 'FINAL' ? 'the final payment' : 'a part payment'}.</p>
        <button className="btn" type="submit" disabled={action.busy}>Save payment</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
