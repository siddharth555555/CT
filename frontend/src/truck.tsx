/**
 * "Truck arrived": the big button on the overview and the material page, and the sheet it opens.
 * Shown to the roles that record deliveries, on a site that isn't handed over and has a supplier.
 */
import { useState, type FormEvent } from 'react'
import { api, type ProjectSupplier } from './api'
import { go, here, useAction } from './hooks'
import { itemName, todayIso, unitName, units } from './format'
import { ErrorText } from './ui'
import { Icon, Sheet } from './shell'

export function TruckButton({ projectId, suppliers, secondary }: { projectId: number; suppliers: ProjectSupplier[]; secondary?: boolean }) {
  const [open, setOpen] = useState(false)
  return (
    <>
      <button type="button" className={secondary ? 'btn secondary' : 'btn'} onClick={() => setOpen(true)}><Icon name="orders" />Truck arrived</button>
      <Sheet open={open} title="Truck arrived" tag="Record it now, check it after" onClose={() => setOpen(false)}>
        {suppliers.length === 0
          ? <p className="muted">Add the supplier first, under People on the overview.</p>
          : <TruckForm projectId={projectId} suppliers={suppliers} />}
      </Sheet>
    </>
  )
}

/**
 * A truck at the gate with no order placed before: who sent it, what and how much, where the phone is,
 * and the bill if it came along. Saves the order and the truck together, then opens the order.
 */
function TruckForm({ projectId, suppliers }: { projectId: number; suppliers: ProjectSupplier[] }) {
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
      <form className="form" onSubmit={submit}>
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
          <label>Bill or challan no.<span className="hint">Optional</span><input maxLength={60} value={billNo} onChange={(e) => setBillNo(e.target.value)} /></label>
          <label>Bill amount (₹)<span className="hint">With GST</span><input type="number" min={0} step="any" disabled={!billNo.trim()} value={billAmount} onChange={(e) => setBillAmount(e.target.value)} /></label>
        </div>
        <button className="btn" type="submit" disabled={action.busy}>{action.busy ? 'Saving…' : 'Save truck'}</button>
        <ErrorText error={action.error} />
        <p className="small muted">No order needed first: this saves the order and the truck together, then opens it to check.</p>
      </form>
  )
}
