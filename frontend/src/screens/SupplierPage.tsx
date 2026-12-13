/**
 * A supplier's own page: business details, where they deliver (pincodes or the whole city), the rate list
 * with fixed categories, and Publish. The page goes live at once on publish (CT can hide a fake one later);
 * the backend says in plain words what is still missing.
 */
import { useState, type FormEvent } from 'react'
import { api, ApiError, type CatalogItem, type SupplierProfile } from '../api'
import { useAction, useLoad, useShell } from '../hooks'
import { day, rupees, stars, units, unitName } from '../format'
import { ConfirmButton, ErrorText, Loading, Page } from '../ui'
import { Select, Sheet } from '../shell'

export default function SupplierPage({ onChanged }: { onChanged: () => void }) {
  const shell = useShell()
  const { data, error, reload } = useLoad(() => api.supplierProfile()
    .catch((e: unknown) => { if (e instanceof ApiError && e.status === 404) return null; throw e }), 'supplier-profile')
  const action = useAction()
  const after = () => { reload(); onChanged(); shell?.reloadHome() }

  if (data === undefined) return <Loading error={error} />
  if (data === null) {
    return (
      <Page title="Your supplier page">
        <p>Make a page so owners and contractors can find you, see your rates and add you to their site.</p>
        <button type="button" className="btn" disabled={action.busy} onClick={() => void action.run(api.becomeSupplier, after)}>Start my page</button>
        <ErrorText error={action.error} />
      </Page>
    )
  }
  const p = data
  return (
    <Page title={p.businessName ?? 'Your supplier page'}
      sub={p.listed ? <>Your page is live. {stars(p.rating)}{p.reviewCount ? ` from ${p.reviewCount}` : ''}.</> : 'Not live yet: buyers can’t find you.'}>
      {p.hidden && <p className="panel callout">CT hid your page: {p.hiddenReason}. Fix it and write to CT support to have it shown again.</p>}
      {!p.listed && p.missing.length > 0 && (
        <section className="panel callout stack">
          <p><strong>Before your page can go live:</strong></p>
          <ul>{p.missing.map((m) => <li key={m}>{m}</li>)}</ul>
        </section>
      )}
      <div className="btns" style={{ marginBottom: 16 }}>
        {p.listed
          ? <ConfirmButton className="btn secondary" label="Take page down" question="Take your page down?" yes="Take it down"
              detail="Buyers won’t find you in the market. Sites that already added you can still order." busy={action.busy}
              onYes={() => void action.run(() => api.publish(false), after)} />
          : <button type="button" className="btn" disabled={action.busy || p.missing.length > 0}
              onClick={() => void action.run(() => api.publish(true), after)}>Publish my page</button>}
      </div>
      <ErrorText error={action.error} />
      <Profile p={p} onSaved={after} />
      <Catalog items={p.items} onChanged={after} />
    </Page>
  )
}

function Profile({ p, onSaved }: { p: SupplierProfile; onSaved: () => void }) {
  const [businessName, setBusinessName] = useState(p.businessName ?? '')
  const [city, setCity] = useState(p.city ?? '')
  const [about, setAbout] = useState(p.about ?? '')
  const [gstNo, setGstNo] = useState(p.gstNo ?? '')
  const [lead, setLead] = useState(p.leadTimeDays != null ? String(p.leadTimeDays) : '')
  const [minOrder, setMinOrder] = useState(p.minOrderText ?? '')
  const [charge, setCharge] = useState(p.deliveryChargeText ?? '')
  const [citywide, setCitywide] = useState(p.citywide)
  const [pins, setPins] = useState(p.pincodes.join(', '))
  const action = useAction()
  const [saved, setSaved] = useState(false)

  const submit = (e: FormEvent) => {
    e.preventDefault()
    setSaved(false)
    void action.run(() => api.saveSupplierProfile({
      businessName: businessName.trim(), city: city.trim() || undefined, about: about.trim() || undefined,
      gstNo: gstNo.trim() || undefined, leadTimeDays: lead ? Number(lead) : undefined,
      minOrderText: minOrder.trim() || undefined, deliveryChargeText: charge.trim() || undefined, citywide,
      pincodes: pins.split(/[\s,]+/).filter(Boolean),
    }), () => { setSaved(true); onSaved() })
  }

  return (
    <section className="card" aria-labelledby="biz">
      <h2 id="biz">Business details</h2>
      <form className="form" onSubmit={submit}>
        <label>Shop or business name<input required maxLength={120} value={businessName} onChange={(e) => setBusinessName(e.target.value)} placeholder="Gupta Building Material" /></label>
        <div className="pair">
          <label>City<input maxLength={80} value={city} onChange={(e) => setCity(e.target.value)} /></label>
          <label>GST number<span className="hint">Optional</span><input maxLength={20} value={gstNo} onChange={(e) => setGstNo(e.target.value)} /></label>
        </div>
        <label>About<span className="hint">What you sell, since when, brands</span><textarea maxLength={500} value={about} onChange={(e) => setAbout(e.target.value)} /></label>
        <fieldset className="choice">
          <legend>Where do you deliver?</legend>
          <label><input type="radio" name="area" checked={!citywide} onChange={() => setCitywide(false)} /><strong>These pincodes</strong><span>List them below</span></label>
          <label><input type="radio" name="area" checked={citywide} onChange={() => setCitywide(true)} /><strong>Whole city</strong><span>Anywhere in your city</span></label>
        </fieldset>
        {!citywide && <label>Pincodes<span className="hint">6 digits each, with commas</span><input inputMode="numeric" value={pins} onChange={(e) => setPins(e.target.value)} placeholder="452001, 452010" /></label>}
        <div className="pair">
          <label>Usual delivery (days)<input type="number" min={0} max={60} value={lead} onChange={(e) => setLead(e.target.value)} /></label>
          <label>Minimum order<span className="hint">Optional</span><input maxLength={120} value={minOrder} onChange={(e) => setMinOrder(e.target.value)} placeholder="50 bags" /></label>
        </div>
        <label>Delivery charge<span className="hint">Optional</span><input maxLength={120} value={charge} onChange={(e) => setCharge(e.target.value)} placeholder="Free above ₹20,000" /></label>
        <button className="btn" type="submit" disabled={action.busy}>Save details</button>
        {saved && <p className="good small" role="status">Saved.</p>}
        <ErrorText error={action.error} />
      </form>
    </section>
  )
}

function Catalog({ items, onChanged }: { items: CatalogItem[]; onChanged: () => void }) {
  const [editing, setEditing] = useState<CatalogItem | 'new' | null>(null)
  const action = useAction()
  return (
    <section aria-labelledby="cat">
      <div className="row"><h2 id="cat">Your rate list</h2>
        <button type="button" className="btn small-btn" onClick={() => setEditing('new')}>Add item</button></div>
      {items.length === 0 ? <p className="muted">No items yet. Add what you sell with its rate.</p> : (
        <ul className="list">
          {items.map((i) => (
            <li key={i.id} className="item row num">
              <span>
                <strong>{i.name}</strong>
                <span className="small muted">{i.categoryLabel}. {i.rate != null ? `${rupees(i.rate)} a ${unitName(i.unit).toLowerCase()}` : 'Rate on request'}. Updated {day(i.rateUpdatedAt)}.</span>
              </span>
              <span className="row-btns">
                <button type="button" className="btn quiet small-btn" onClick={() => setEditing(i)}>Change</button>
                <ConfirmButton className="btn secondary small-btn" label="Remove" question={`Remove ${i.name}?`} yes="Remove"
                  busy={action.busy} onYes={() => void action.run(() => api.removeListing(i.id), onChanged)} />
              </span>
            </li>
          ))}
        </ul>
      )}
      <ErrorText error={action.error} />
      <Sheet open={editing !== null} title={editing === 'new' ? 'Add an item' : 'Change item'} onClose={() => setEditing(null)}>
        {editing !== null && <ItemForm item={editing === 'new' ? undefined : editing} onSaved={() => { setEditing(null); onChanged() }} />}
      </Sheet>
    </section>
  )
}

function ItemForm({ item, onSaved }: { item?: CatalogItem; onSaved: () => void }) {
  const categories = useLoad(api.categories, 'categories')
  const [category, setCategory] = useState(item?.category ?? '')
  const [name, setName] = useState(item?.name ?? '')
  const [unit, setUnit] = useState(item?.unit ?? 'BAG')
  const [rate, setRate] = useState(item?.rate != null ? String(item.rate) : '')
  const [minQty, setMinQty] = useState(item?.minQty != null ? String(item.minQty) : '')
  const [note, setNote] = useState(item?.deliveryNote ?? '')
  const action = useAction()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const body = { category, name: name.trim(), unit, rate: rate ? Number(rate) : undefined, minQty: minQty ? Number(minQty) : undefined, deliveryNote: note.trim() || undefined }
    void action.run(() => item ? api.updateListing(item.id, body) : api.addListing(body), onSaved)
  }
  return (
    <form className="form" onSubmit={submit}>
      <label>Category
        <Select required value={category} onChange={setCategory}>
          <option value="">Choose</option>
          {(categories.data ?? []).map((c) => <option key={c.code} value={c.code}>{c.label}</option>)}
        </Select>
      </label>
      <label>Item<span className="hint">Brand and size, e.g. UltraTech PPC 50 kg</span><input required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} /></label>
      <div className="pair">
        <label>Rate (₹)<input type="number" min={0} step="any" value={rate} onChange={(e) => setRate(e.target.value)} /></label>
        <label>Per
          <Select value={unit} onChange={setUnit}>{units.map((u) => <option key={u} value={u}>{unitName(u)}</option>)}</Select>
        </label>
      </div>
      <div className="pair">
        <label>Minimum quantity<span className="hint">Optional</span><input type="number" min={0} step="any" value={minQty} onChange={(e) => setMinQty(e.target.value)} /></label>
        <label>Note<span className="hint">Optional</span><input maxLength={200} value={note} onChange={(e) => setNote(e.target.value)} placeholder="Same-day before 11 am" /></label>
      </div>
      <button className="btn" type="submit" disabled={action.busy}>{item ? 'Save' : 'Add item'}</button>
      <ErrorText error={action.error} />
    </form>
  )
}
