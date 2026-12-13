/**
 * Home: what each person sees first, by role.
 *   Owner: each site with what's been paid, what waits for the dealer and what's still due, plus Find suppliers.
 *   Contractor: each site with open orders and dealer balances, plus Find suppliers.
 *   Supplier: new orders, deliveries to make, payments to confirm, their page. No marketplace.
 *   Site team (architect, engineer, supervisor, viewer): only their sites.
 *   CT admin: a link to the admin screens.
 * "New site" opens a sheet: contractor or owner first. Someone with nothing yet can also start a supplier page.
 */
import { useState, type FormEvent } from 'react'
import { api, type ContractType, type Home, type PlanSource, type ProjectSummary, type ProjectType } from '../api'
import { go, useAction, useLoad } from '../hooks'
import { roleName, rupees } from '../format'
import { ErrorText, Page } from '../ui'
import { Icon, Sheet, Select } from '../shell'

const statusWord = { PLANNING: 'Planning', ACTIVE: 'Work going on', ON_HOLD: 'On hold', COMPLETED: 'Handed over' } as const
const statusTone = { PLANNING: 'good', ACTIVE: 'going', ON_HOLD: '', COMPLETED: 'good' } as const

export default function Sites({ projects, home, onCreated }: { projects: ProjectSummary[]; home: Home; onCreated: () => void }) {
  const sites = projects.filter((p) => p.myRole !== 'SUPPLIER')
  const [open, setOpen] = useState(false)
  const action = useAction()
  const going = sites.filter((p) => p.status === 'ACTIVE').length
  const newSite = <button type="button" className="btn" onClick={() => setOpen(true)}><Icon name="plus" />New site</button>
  const card = (id: number) => home.sites.find((c) => c.id === id)
  const sup = home.supplier
  const nothing = sites.length === 0 && !sup

  return (
    <Page title={home.name ? `Hello, ${home.name.split(' ')[0]}` : 'Home'} actions={sites.length > 0 || !sup ? newSite : undefined}
      sub={sites.length ? `${sites.length} ${sites.length === 1 ? 'site' : 'sites'}. ${going} with work going on.` : undefined}>
      {sup && <SupplierPanel sup={sup} />}
      {home.admin && (
        <a className="card" href="#/admin" style={{ textDecoration: 'none', color: 'inherit' }}>
          <strong>CT admin</strong><span className="small muted">Categories, reported pages, hide a fake page, audit log.</span>
        </a>
      )}
      {(sites.length > 0 || !sup) && <div className="phone-only" style={{ flexDirection: 'column' }}>{newSite}</div>}
      {nothing && (
        <section className="panel stack">
          <p>No sites yet. Set up your first one with New site.</p>
          <p className="small muted">Do you sell building material? Make your own supplier page so owners and contractors can find you.</p>
          <button type="button" className="btn secondary" disabled={action.busy}
            onClick={() => void action.run(async () => { await api.becomeSupplier(); onCreated(); go('/supplier/page') })}>I sell material</button>
          <ErrorText error={action.error} />
        </section>
      )}
      {sites.length > 0 && <h2>Your sites</h2>}
      <div className="two">
        {sites.map((p) => {
          const c = card(p.id)
          return (
            <a key={p.id} className="card" href={`#/p/${p.id}`} style={{ textDecoration: 'none', color: 'inherit', gap: 10 }}>
              <span className="row" style={{ alignItems: 'flex-start' }}>
                <span className="stack" style={{ gap: 2 }}>
                  <strong style={{ fontSize: 20, fontWeight: 700 }}>{p.name}</strong>
                  <span className="small muted">{p.projectType === 'RENOVATION' ? 'Renovation' : 'New build'}. You’re the {roleName[p.myRole].toLowerCase()}.</span>
                </span>
                {p.status && <span className={`pill ${statusTone[p.status]}`}>{statusWord[p.status]}</span>}
              </span>
              {c?.side && (
                <span className="small num stack" style={{ gap: 2 }}>
                  <span>{c.openOrders} open {c.openOrders === 1 ? 'order' : 'orders'}{c.lateOrders ? <>, <span className="waiting">{c.lateOrders} late</span></> : null}</span>
                  {c.paid != null && <span>Paid {rupees(c.paid)}{c.pending ? `, ${rupees(c.pending)} waiting for dealers to confirm` : ''}</span>}
                  {c.due ? <span>Still due to dealers {rupees(c.due)}</span> : null}
                  {c.notReceived > 0 && <span className="waiting">{c.notReceived} {c.notReceived === 1 ? 'payment' : 'payments'} a dealer says didn’t arrive</span>}
                  {c.receiptsWaiting > 0 && <span className="waiting">{c.receiptsWaiting} money {c.receiptsWaiting === 1 ? 'entry' : 'entries'} from dealers to confirm</span>}
                </span>
              )}
            </a>
          )
        })}
      </div>
      {home.market && (
        <a className="card" href="#/market" style={{ textDecoration: 'none', color: 'inherit', marginTop: 12 }}>
          <span className="row"><strong>Find suppliers</strong><Icon name="search" /></span>
          <span className="small muted">Compare rates, delivery areas and reviews, then add a dealer to your site.</span>
        </a>
      )}
      <Sheet open={open} title="Set up a new site" onClose={() => setOpen(false)}>
        <NewSite sites={sites} onCreated={() => { setOpen(false); onCreated() }} />
      </Sheet>
    </Page>
  )
}

/** A supplier's own work at a glance: new orders, trucks to send, payments to confirm, money due. */
function SupplierPanel({ sup }: { sup: NonNullable<Home['supplier']> }) {
  const stats: [string, string | number, string, boolean][] = [
    ['New orders', sup.newOrders, '#/supplier', sup.newOrders > 0],
    ['To deliver', sup.toDeliver, '#/supplier', false],
    ['Payments to confirm', sup.toConfirm, '#/supplier/payments', sup.toConfirm > 0],
    ['Due to you', rupees(sup.due) || '₹0', '#/supplier/payments', false],
  ]
  return (
    <section className="card" aria-labelledby="sup">
      <div className="head">
        <h2 id="sup">{sup.businessName ?? 'Your supplier page'}</h2>
        <a href="#/supplier/page">{sup.listed ? 'Page is live' : 'Finish your page'}</a>
      </div>
      {sup.hiddenReason && <p className="waiting small">CT hid your page: {sup.hiddenReason}. Fix it and write to CT support.</p>}
      {!sup.listed && !sup.hiddenReason && <p className="small muted">Your page isn’t live yet, so buyers can’t find you. Sites that added you can still order.</p>}
      <dl className="figures num">
        {stats.map(([label, value, href, hot]) => (
          <div key={label}><dt><a href={href}>{label}</a></dt><dd className={hot ? 'waiting' : undefined}>{value}</dd></div>
        ))}
      </dl>
      <p className="row small" style={{ gap: 16, flexWrap: 'wrap' }}>
        <a href="#/supplier/page">My page and rates</a><a href="#/supplier/sales">Sales</a><a href="#/supplier/reviews">Reviews</a>
      </p>
    </section>
  )
}

const planHint: Record<PlanSource, string> = {
  STANDARD: 'All the usual stages, from soil test to handover.',
  TEMPLATE: 'A plan you saved from one of your sites.',
  SITE: 'The same stages as another site: your own stages, removed stages and order come along.',
  EMPTY: 'Only handover. Add the stages you need on the Stages tab.',
}

function NewSite({ sites, onCreated }: { sites: ProjectSummary[]; onCreated: () => void }) {
  const [name, setName] = useState('')
  const [type, setType] = useState<ProjectType>('NEW_BUILD')
  const [floors, setFloors] = useState('2')
  const [contract, setContract] = useState('')
  const [contractType, setContractType] = useState<ContractType>('LABOUR_ONLY')
  const [as, setAs] = useState<'OWNER' | 'CONTRACTOR'>('OWNER')
  const [ownerPhone, setOwnerPhone] = useState('')
  const [ownerName, setOwnerName] = useState('')
  const [plan, setPlan] = useState<PlanSource>('STANDARD')
  const [template, setTemplate] = useState('')
  const [fromSite, setFromSite] = useState('')
  const templates = useLoad(() => api.myTemplates(), 'templates')
  const mine = templates.data ?? []
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const p = await api.createProject({
        name: name.trim(), projectType: type,
        floors: type === 'NEW_BUILD' ? Number(floors) : undefined,
        contractValue: contract ? Number(contract) : undefined, contractType, myRole: as,
        ...(as === 'CONTRACTOR' && ownerPhone.trim() ? { ownerPhone: ownerPhone.trim(), ownerName: ownerName.trim() || undefined } : {}),
        planSource: plan,
        planTemplate: plan === 'TEMPLATE' ? template || mine[0]?.name : undefined,
        planFromProjectId: plan === 'SITE' ? Number(fromSite || sites[0]?.id) : undefined,
      })
      onCreated()
      go(`/p/${p.id}`)
    })
  }

  return (
      <form className="form" onSubmit={submit}>
        <fieldset className="choice">
          <legend>On this site, you are the</legend>
          <label><input type="radio" name="as" checked={as === 'CONTRACTOR'} onChange={() => setAs('CONTRACTOR')} /><strong>Contractor</strong><span>I build it</span></label>
          <label><input type="radio" name="as" checked={as === 'OWNER'} onChange={() => setAs('OWNER')} /><strong>Owner</strong><span>It’s my house</span></label>
        </fieldset>
        <label>Name<input required maxLength={200} value={name} onChange={(e) => setName(e.target.value)} placeholder="Sharma house" /></label>
        <div className="pair">
          <label>Type
            <Select value={type} onChange={(v) => setType(v as ProjectType)}>
              <option value="NEW_BUILD">New build</option>
              <option value="RENOVATION">Renovation</option>
            </Select>
          </label>
          {type === 'NEW_BUILD' && (
            <label>Floors<span className="hint">Ground = 1</span>
              <input type="number" min={1} max={50} required value={floors} onChange={(e) => setFloors(e.target.value)} />
            </label>
          )}
        </div>
        <label>Contract
          <Select value={contractType} onChange={(v) => setContractType(v as ContractType)}>
            <option value="LABOUR_ONLY">Labour only (owner buys material)</option>
            <option value="LABOUR_MATERIAL">Labour and material</option>
            <option value="TURNKEY">Turnkey (fixed price, all in)</option>
          </Select>
        </label>
        {as === 'CONTRACTOR' && (
          <div className="pair">
            <label>Owner’s mobile<span className="hint">Optional</span>
              <input type="tel" value={ownerPhone} onChange={(e) => setOwnerPhone(e.target.value)} />
            </label>
            <label>Owner’s name<input maxLength={120} value={ownerName} onChange={(e) => setOwnerName(e.target.value)} /></label>
          </div>
        )}
        <label>Contract value (₹)<span className="hint">Optional</span>
          <input type="number" min={0} inputMode="numeric" value={contract} onChange={(e) => setContract(e.target.value)} />
        </label>
        <label>Stages<span className="hint">{planHint[plan]}</span>
          <Select value={plan} onChange={(v) => setPlan(v as PlanSource)}>
            <option value="STANDARD">Standard plan</option>
            {mine.length > 0 && <option value="TEMPLATE">One of my templates</option>}
            {sites.length > 0 && <option value="SITE">Copy another site</option>}
            <option value="EMPTY">Start empty</option>
          </Select>
        </label>
        {plan === 'TEMPLATE' && (
          <label>Template
            <Select value={template || mine[0]?.name || ''} onChange={setTemplate}>
              {mine.map((t) => <option key={t.name} value={t.name}>{t.name} ({t.stages} stages)</option>)}
            </Select>
          </label>
        )}
        {plan === 'SITE' && (
          <label>Copy stages from
            <Select value={fromSite || String(sites[0]?.id ?? '')} onChange={setFromSite}>
              {sites.map((p) => <option key={p.id} value={String(p.id)}>{p.name}</option>)}
            </Select>
          </label>
        )}
        <button className="btn" type="submit" disabled={action.busy}>{as === 'CONTRACTOR' && ownerPhone.trim() ? 'Create site and invite' : 'Create site'}</button>
        <ErrorText error={action.error} />
      </form>
  )
}
