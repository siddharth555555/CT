/**
 * One order, seen by the site team or by its supplier. Per line: each truck (F16) with its photos, where
 * it was recorded and the site's check (confirm, dispute, or fix the count), then the bill (F14) with its
 * amount and files. The supplier accepts or turns down a new order and records trucks and bills; the site
 * team checks each truck and records payments. A payment counts as paid only once the supplier says it
 * arrived; the supplier can also enter money they got, for the buyer to confirm. After a delivery the buyer
 * can rate the supplier. The supplier sees the site's address and phone once they accept.
 */
import { useState, type FormEvent } from 'react'
import { api, type Delivery as Truck, type Order, type OrderLine, type Payment, type PaymentKind, type Role } from '../api'
import { here, useAction, useLoad } from '../hooks'
import { day, deliveryName, itemName, unitName, modeName, orderStatusName, paymentModes, paymentStateName, paymentStatusName, qty, rupees, stars, todayIso } from '../format'
import { ConfirmButton, ErrorText, Loading, Page, ProjectTabs, StarPicker } from '../ui'
import { Attachments } from '../attachments'
import { canCheckDelivery, canRecordDelivery, canRejectTruck, orderFilesOpen, seesRates } from '../rules'
import { Select } from '../shell'

export default function OrderDetail({ projectId, role, me, orderId, completed }: {
  projectId: number; role: Role; me: number; orderId: number; completed: boolean
}) {
  const { data: order, error, reload: reloadOrder } = useLoad(() => api.order(projectId, orderId), `order-${projectId}-${orderId}`)
  const receipts = useLoad(() => api.receipts(projectId, { orderId }).catch(() => []), `receipts-${projectId}-${orderId}`)
  const action = useAction()
  const [expectedOn, setExpectedOn] = useState('')
  const reload = () => { reloadOrder(); receipts.reload() }

  if (!order) return <Loading error={error} />
  const supplier = role === 'SUPPLIER'
  const open = order.status === 'ACCEPTED' || order.status === 'PARTLY_DELIVERED'
  const act = (fn: () => Promise<unknown>) => void action.run(fn, reload)

  return (
    <Page
      back={supplier ? { href: '#/supplier', label: 'Your orders' } : { href: `#/p/${projectId}/orders`, label: 'Orders' }}
      title={order.opening ? 'Old dues' : `Order ${order.id}`}
      sub={<>{order.supplierName ?? order.supplierPhone}. Placed {day(order.placedAt)}. {order.opening ? 'Entered as an opening balance.' : `${orderStatusName[order.status]}.`}
        {order.expectedOn && !order.opening && <> Expected {day(order.expectedOn)}.{order.late && <span className="waiting"> Late.</span>}</>}</>}
      tabs={supplier ? undefined : <ProjectTabs projectId={projectId} role={role} current="orders" />}
    >
      {order.status === 'PLACED' && (
        <section className="panel callout stack">
          <p>{supplier ? 'A new order for you. Can you supply it?' : 'Waiting for the supplier to accept.'}</p>
          {supplier && (
            <label className="form">When can it reach the site?<span className="hint">{order.expectedOn ? `The site asked for ${day(order.expectedOn)}` : 'Optional'}</span>
              <input type="date" min={todayIso()} value={expectedOn || order.expectedOn || ''} onChange={(e) => setExpectedOn(e.target.value)} />
            </label>
          )}
          <div className="btns">
            {supplier && <>
              <button className="btn" type="button" disabled={action.busy} onClick={() => act(() => api.acceptOrder(projectId, order.id, expectedOn || undefined))}>Accept order</button>
              <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.orderAction(projectId, order.id, 'reject'))}>Can’t supply</button>
            </>}
            {/* The owner, or whoever placed it, answers for a supplier who isn't on the app yet; the backend checks. */}
            {(role === 'OWNER' || order.placedBy === me) && <>
              <button className="btn quiet" type="button" disabled={action.busy} onClick={() => act(() => api.orderAction(projectId, order.id, 'accept'))}>Accept for supplier</button>
              <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.orderAction(projectId, order.id, 'cancel'))}>Cancel order</button>
            </>}
          </div>
        </section>
      )}
      <ErrorText error={action.error} />
      {supplier && order.site && (
        <section className="panel stack" aria-label="Delivery address">
          <p><strong>Deliver to {order.site.name}</strong></p>
          <p className="small">{order.site.address ?? 'The site hasn’t added its address yet.'}</p>
          {order.site.phone && <p className="small">Site contact: <a href={`tel:${order.site.phone}`}>{order.site.phone}</a></p>}
        </section>
      )}

      <section aria-labelledby="lines">
        <h2 id="lines">Items</h2>
        <ul className="list">
          {order.lines.map((l) => (
            <li key={l.id} style={{ padding: '14px 0' }} className="stack">
              <div className="row"><h3>{l.itemName ?? itemName(l.item)}</h3><span className="num">{l.amount != null ? rupees(l.amount) : ''}</span></div>
              <p className="num small">{qty(l.deliveredQty)} of {qty(l.quantity)} {unitName(l.unit)} delivered{l.rate != null ? ` at ${rupees(l.rate)} each` : ''}.</p>
              {l.deliveries.length > 0 && (
                <ol className="trucks">
                  {l.deliveries.map((t, i) => (
                    <TruckRow key={t.id} n={i + 1} truck={t} line={l} order={order} projectId={projectId} role={role} me={me} onChanged={reload} />
                  ))}
                </ol>
              )}
              {open && !completed && canRecordDelivery(role) && l.deliveredQty < l.quantity && <RecordTruck projectId={projectId} order={order} line={l} onSaved={reload} />}
              {l.deliveredQty > 0 && <Bill projectId={projectId} order={order} line={l} role={role} me={me} onSaved={reload} />}
            </li>
          ))}
        </ul>
      </section>

      {order.money && (
        <section aria-labelledby="money">
          <h2 id="money">Money</h2>
          <dl className="figures num">
            <div><dt>Order total</dt><dd>{rupees(order.money.total) || 'No rates'}</dd></div>
            <div><dt>Billed</dt><dd>{rupees(order.billed) || 'No bill yet'}</dd></div>
            <div><dt>Paid (confirmed)</dt><dd>{rupees(order.money.paid)}</dd></div>
            {order.money.pending > 0 && <div><dt>Waiting for supplier</dt><dd className="waiting">{rupees(order.money.pending)}</dd></div>}
            <div><dt>Balance</dt><dd>{rupees(order.money.balance)}</dd></div>
            <div><dt>Status</dt><dd style={{ fontSize: 18 }}>{paymentStatusName[order.money.status]}</dd></div>
          </dl>
          {order.payments && order.payments.length > 0 && (
            <ul className="list" style={{ marginTop: 12 }}>
              {order.payments.map((p) => (
                <PaymentRow key={p.id} p={p} supplier={supplier} projectId={projectId} onChanged={reload} />
              ))}
            </ul>
          )}
          <Receipts receipts={receipts.data ?? []} supplier={supplier} projectId={projectId} onChanged={reload} />
          {supplier && order.status !== 'REJECTED' && order.status !== 'CANCELLED' && <GotMoney projectId={projectId} order={order} onSaved={reload} />}
          {!supplier && role !== 'VIEWER' && order.money.status !== 'PAID' && order.status !== 'REJECTED' && order.status !== 'CANCELLED' && (
            <RecordPayment projectId={projectId} order={order} onSaved={reload} />
          )}
        </section>
      )}
      {!supplier && order.money && !order.opening && order.lines.some((l) => l.deliveredQty > 0) && (
        <Rate projectId={projectId} orderId={order.id} />
      )}
    </Page>
  )
}

/** One payment with the supplier's answer; the supplier answers here ("Are you sure?" first). */
function PaymentRow({ p, supplier, projectId, onChanged }: { p: Payment; supplier: boolean; projectId: number; onChanged: () => void }) {
  const action = useAction()
  const tone = p.state === 'CONFIRMED' ? 'pill good' : 'pill wait'
  return (
    <li className="stack" style={{ padding: '10px 0' }}>
      <div className="row num">
        <span>{day(p.paidOn)}, {modeName(p.mode)}{p.reference ? `, ${p.reference}` : ''}{p.batchId ? ', part of a lump sum' : ''}</span>
        <strong>{rupees(p.amount)}</strong>
      </div>
      <span><span className={tone}>{paymentStateName[p.state]}</span>{p.ackNote ? <span className="small muted"> {p.ackNote}</span> : null}</span>
      {supplier && p.state !== 'CONFIRMED' && p.orderId != null && (
        <div className="btns">
          <ConfirmButton label="I got it" question={`Did ${rupees(p.amount)} reach you?`} yes="Yes, I got it" busy={action.busy}
            detail="Once you confirm, the site sees it as paid and you can’t take it back."
            onYes={() => void action.run(() => api.answerPayment(projectId, p.id, true), onChanged)} />
          {p.state === 'PENDING' && (
            <ConfirmButton className="btn secondary" label="Didn’t get it" question="Tell the site it didn’t arrive?" yes="It didn’t arrive" busy={action.busy}
              detail="The site sees a warning to check the transfer. You can still confirm later."
              onYes={() => void action.run(() => api.answerPayment(projectId, p.id, false), onChanged)} />
          )}
        </div>
      )}
      <ErrorText error={action.error} />
    </li>
  )
}

/** Money the supplier entered as received; the buyer confirms it (then it counts as paid) or says it's wrong. */
function Receipts({ receipts, supplier, projectId, onChanged }: { receipts: import('../api').Receipt[]; supplier: boolean; projectId: number; onChanged: () => void }) {
  const action = useAction()
  const open = receipts.filter((r) => r.status !== 'CONFIRMED')
  if (open.length === 0) return null
  return (
    <div className="stack" style={{ marginTop: 12 }}>
      <h3>Money the supplier says they got</h3>
      <ul className="list">
        {open.map((r) => (
          <li key={r.id} className="stack" style={{ padding: '10px 0' }}>
            <div className="row num"><span>{day(r.receivedOn)}, {modeName(r.mode)}{r.reference ? `, ${r.reference}` : ''}</span><strong>{rupees(r.amount)}</strong></div>
            {r.status === 'REJECTED'
              ? <span className="small waiting">The site said this is wrong{r.decisionNote ? `: ${r.decisionNote}` : ''}.</span>
              : supplier ? <span className="small muted">Waiting for the site to confirm.</span> : (
                <div className="btns">
                  <ConfirmButton label="Yes, we paid this" question={`Confirm ${rupees(r.amount)} paid?`} yes="Confirm" busy={action.busy}
                    detail="It is added to this order as a payment."
                    onYes={() => void action.run(() => api.decideReceipt(projectId, r.id, true), onChanged)} />
                  <ConfirmButton className="btn secondary" label="That’s wrong" question="Say this payment is wrong?" yes="It’s wrong" busy={action.busy}
                    onYes={() => void action.run(() => api.decideReceipt(projectId, r.id, false), onChanged)} />
                </div>
              )}
          </li>
        ))}
      </ul>
      <ErrorText error={action.error} />
    </div>
  )
}

/** The supplier enters money that reached them (e.g. cash at the shop). The site confirms it. */
function GotMoney({ projectId, order, onSaved }: { projectId: number; order: Order; onSaved: () => void }) {
  const [amount, setAmount] = useState('')
  const [mode, setMode] = useState('CASH')
  const [on, setOn] = useState(todayIso())
  const [reference, setReference] = useState('')
  const action = useAction()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.addReceipt(projectId, order.id, { amount: Number(amount), mode, receivedOn: on, reference: reference.trim() || undefined }), onSaved)
  }
  return (
    <details style={{ marginTop: 12 }}>
      <summary>I got money for this order</summary>
      <form className="form" onSubmit={submit}>
        <div className="pair">
          <label>Amount (₹)<input type="number" min={1} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
          <label>How<Select value={mode} onChange={setMode}>{paymentModes.map(([c, l]) => <option key={c} value={c}>{l}</option>)}</Select></label>
        </div>
        <div className="pair">
          <label>Date<input type="date" required max={todayIso()} value={on} onChange={(e) => setOn(e.target.value)} /></label>
          <label>Reference<span className="hint">Optional</span><input maxLength={100} value={reference} onChange={(e) => setReference(e.target.value)} /></label>
        </div>
        <p className="small muted">The site is asked to confirm it; then it counts as paid.</p>
        <button className="btn" type="submit" disabled={action.busy}>Send to the site</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

/** The buyer rates the supplier after something was delivered; one review per order, can be changed. */
function Rate({ projectId, orderId }: { projectId: number; orderId: number }) {
  const { data, reload } = useLoad(() => api.review(projectId, orderId).catch(() => undefined), `review-${projectId}-${orderId}`)
  const [rating, setRating] = useState(0)
  const [comment, setComment] = useState('')
  const [editing, setEditing] = useState(false)
  const action = useAction()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.rate(projectId, orderId, { rating, comment: comment.trim() || undefined }), () => { setEditing(false); reload() })
  }
  return (
    <section aria-labelledby="rate">
      <h2 id="rate">Rate this supplier</h2>
      {data && !editing ? (
        <div className="stack">
          <p className="num">{stars(data.rating)}{data.comment ? `: ${data.comment}` : ''}</p>
          {data.reply && <p className="small muted">Their reply: {data.reply}</p>}
          <button type="button" className="btn quiet small-btn" onClick={() => { setRating(data.rating); setComment(data.comment ?? ''); setEditing(true) }}>Change my review</button>
        </div>
      ) : (
        <form className="form" onSubmit={submit}>
          <StarPicker value={rating} onChange={setRating} />
          <label>Comment<span className="hint">Optional. Other buyers see it</span><input maxLength={300} value={comment} onChange={(e) => setComment(e.target.value)} /></label>
          <button className="btn" type="submit" disabled={action.busy || rating === 0}>Save review</button>
          <ErrorText error={action.error} />
        </form>
      )}
    </section>
  )
}

/**
 * One truck: how much, when, where it was recorded, its photos and the site's check. The site confirms
 * (once the truck has a photo) or disputes it; the owner can still reject a confirmed truck. Whoever records
 * deliveries can fix the count until it is confirmed.
 */
function TruckRow({ n, truck, line, order, projectId, role, me, onChanged }: {
  n: number; truck: Truck; line: OrderLine; order: Order; projectId: number; role: Role; me: number; onChanged: () => void
}) {
  const action = useAction()
  const act = (fn: () => Promise<unknown>) => void action.run(fn, onChanged)
  const tone = truck.status === 'CONFIRMED' ? 'good' : 'waiting'
  return (
    <li className="stack">
      <p className="small num">
        <strong>Truck {n}:</strong> {qty(truck.quantity)} {unitName(line.unit)} on {day(truck.deliveredOn)}.{' '}
        <span className={tone}>{deliveryName[truck.status]}.</span>{' '}
        {truck.latitude != null && truck.longitude != null
          ? <a href={`https://www.google.com/maps?q=${truck.latitude},${truck.longitude}`} target="_blank" rel="noreferrer">See where</a>
          : <span className="muted">No location.</span>}
      </p>
      {truck.status === 'RECORDED' && canCheckDelivery(role) && (
        <div className="btns">
          <button className="btn" type="button" disabled={action.busy || truck.attachments.length === 0} onClick={() => act(() => api.checkDelivery(projectId, order.id, truck.id, true))}>Count is right</button>
          <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.checkDelivery(projectId, order.id, truck.id, false))}>Dispute</button>
          {truck.attachments.length === 0 && <span className="small muted">Add a photo of the truck first.</span>}
        </div>
      )}
      {canRejectTruck(role, truck) && (
        <div className="btns">
          <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.checkDelivery(projectId, order.id, truck.id, false))}>Reject truck</button>
          <span className="small muted">Sends it back as disputed; the dealer can recount.</span>
        </div>
      )}
      <ErrorText error={action.error} />
      <Attachments projectId={projectId} me={me} title="Photos" after={onChanged}
        files={truck.attachments} open={orderFilesOpen(role, order, truck)} hint="Truck, bags or challan, as it arrived."
        add={(file, name) => api.addDeliveryFile(projectId, order.id, truck.id, file, name)} />
      {truck.status !== 'CONFIRMED' && canRecordDelivery(role) && order.status !== 'CANCELLED' && order.status !== 'REJECTED' && (
        <FixCount projectId={projectId} order={order} line={line} truck={truck} onSaved={onChanged} />
      )}
    </li>
  )
}

/** A recount of one truck, e.g. to settle a dispute. The site checks it again; the history keeps both numbers. */
function FixCount({ projectId, order, line, truck, onSaved }: { projectId: number; order: Order; line: OrderLine; truck: Truck; onSaved: () => void }) {
  const [quantity, setQuantity] = useState(String(truck.quantity))
  const action = useAction()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.correctDelivery(projectId, order.id, truck.id, Number(quantity)), onSaved)
  }
  return (
    <details>
      <summary>Fix the count</summary>
      <form className="form" onSubmit={submit}>
        <label>Right quantity ({unitName(line.unit)})<input type="number" min={0} step="any" required value={quantity} onChange={(e) => setQuantity(e.target.value)} /></label>
        <button className="btn" type="submit" disabled={action.busy}>Save count</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

/** Records one truck unloading, with where the phone is (if allowed) and the bill if it came with one. */
function RecordTruck({ projectId, order, line, onSaved }: { projectId: number; order: Order; line: OrderLine; onSaved: () => void }) {
  const [quantity, setQuantity] = useState(String(line.quantity - line.deliveredQty))
  const [on, setOn] = useState(todayIso())
  const [withPlace, setWithPlace] = useState(true)
  const [billNo, setBillNo] = useState('')
  const [billAmount, setBillAmount] = useState('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const place = withPlace ? await here() : undefined
      await api.recordDelivery(projectId, order.id, line.id, {
        quantity: Number(quantity), deliveredOn: on, ...place,
        billNo: billNo.trim() || undefined, billAmount: billNo.trim() && billAmount ? Number(billAmount) : undefined,
      })
    }, onSaved)
  }

  return (
    <details>
      <summary>Record a truck</summary>
      <form className="form" onSubmit={submit}>
        <div className="pair">
          <label>Quantity ({unitName(line.unit)})<input type="number" min={0} step="any" required value={quantity} onChange={(e) => setQuantity(e.target.value)} /></label>
          <label>Date<input type="date" required max={todayIso()} value={on} onChange={(e) => setOn(e.target.value)} /></label>
        </div>
        <label className="check"><input type="checkbox" checked={withPlace} onChange={(e) => setWithPlace(e.target.checked)} /> Add where I am now<span className="hint">Proof the truck reached the site. Your phone may ask first.</span></label>
        {seesRates(order) && (
          <div className="pair">
            <label>Bill number<span className="hint">Optional</span><input maxLength={60} value={billNo} onChange={(e) => setBillNo(e.target.value)} /></label>
            <label>Bill amount (₹)<span className="hint">With GST</span><input type="number" min={0} step="any" disabled={!billNo.trim()} value={billAmount} onChange={(e) => setBillAmount(e.target.value)} /></label>
          </div>
        )}
        <button className="btn" type="submit" disabled={action.busy}>{action.busy ? 'Saving…' : 'Save truck'}</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

/**
 * The dealer's bill for a line (F14): number, date and amount, a warning when it asks for more than what
 * was delivered is worth, and the bill's photo or PDF.
 */
function Bill({ projectId, order, line, role, me, onSaved }: { projectId: number; order: Order; line: OrderLine; role: Role; me: number; onSaved: () => void }) {
  const [billNo, setBillNo] = useState(line.billNo ?? '')
  const [billDate, setBillDate] = useState(line.billDate ?? '')
  const [billAmount, setBillAmount] = useState(line.billAmount != null ? String(line.billAmount) : '')
  const action = useAction()
  const editable = canRecordDelivery(role) && order.status !== 'CANCELLED' && order.status !== 'REJECTED'

  // A contractor's own order: the bill's amount and file stay with him.
  if (!seesRates(order)) {
    return (
      <p className="small num">
        {line.billNo ? <>Bill {line.billNo}{line.billDate ? `, ${day(line.billDate)}` : ''}. </> : null}
        <span className="muted">The contractor buys this material, so its rate and bill stay with him.</span>
      </p>
    )
  }

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.setBill(projectId, order.id, line.id, {
      billNo: billNo.trim(), billDate: billDate || undefined, billAmount: billAmount ? Number(billAmount) : undefined,
    }), onSaved)
  }

  return (
    <div className="stack">
      <p className="small num">
        {line.billNo
          ? <>Bill {line.billNo}{line.billDate ? `, ${day(line.billDate)}` : ''}{line.billAmount != null ? `, ${rupees(line.billAmount)}` : ', amount not entered'}.</>
          : <span className="muted">No bill details yet.</span>}
      </p>
      {line.billAboveDelivered && line.billAmount != null && line.deliveredAmount != null && (
        <p className="small waiting">Bill is {rupees(line.billAmount - line.deliveredAmount)} more than the {rupees(line.deliveredAmount)} delivered so far.</p>
      )}
      <Attachments projectId={projectId} me={me} title="Bill" after={onSaved}
        files={line.attachments} open={orderFilesOpen(role, order)} hint="Photo or PDF of the dealer’s bill."
        add={(file, name) => api.addBillFile(projectId, order.id, line.id, file, name)} />
      {editable && (
        <details>
          <summary>{line.billNo ? 'Change bill details' : 'Add bill details'}</summary>
          <form className="form" onSubmit={submit}>
            <div className="pair">
              <label>Bill number<input maxLength={60} required value={billNo} onChange={(e) => setBillNo(e.target.value)} /></label>
              <label>Date<input type="date" max={todayIso()} value={billDate} onChange={(e) => setBillDate(e.target.value)} /></label>
            </div>
            <label>Amount (₹)<span className="hint">Total on the bill, with GST</span><input type="number" min={0} step="any" value={billAmount} onChange={(e) => setBillAmount(e.target.value)} /></label>
            <button className="btn" type="submit" disabled={action.busy}>Save bill</button>
            <ErrorText error={action.error} />
          </form>
        </details>
      )}
    </div>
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
            <Select value={mode} onChange={(v) => setMode(v)}>{paymentModes.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</Select>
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
