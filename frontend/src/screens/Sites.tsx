/** "Your sites": a card per site with its status, and "New site", which opens a sheet: contractor or owner first. */
import { useState, type FormEvent } from 'react'
import { api, type ContractType, type PlanSource, type ProjectSummary, type ProjectType } from '../api'
import { go, useAction, useLoad } from '../hooks'
import { roleName } from '../format'
import { ErrorText, Page } from '../ui'
import { Icon, Sheet, Select } from '../shell'

const statusWord = { PLANNING: 'Planning', ACTIVE: 'Work going on', ON_HOLD: 'On hold', COMPLETED: 'Handed over' } as const
const statusTone = { PLANNING: 'good', ACTIVE: 'going', ON_HOLD: '', COMPLETED: 'good' } as const

export default function Sites({ projects, onCreated }: { projects: ProjectSummary[]; onCreated: () => void }) {
  const sites = projects.filter((p) => p.myRole !== 'SUPPLIER')
  const supplies = projects.length > sites.length
  const [open, setOpen] = useState(false)
  const going = sites.filter((p) => p.status === 'ACTIVE').length
  const newSite = <button type="button" className="btn" onClick={() => setOpen(true)}><Icon name="plus" />New site</button>

  return (
    <Page title="Your sites" actions={newSite}
      sub={sites.length ? `${sites.length} ${sites.length === 1 ? 'site' : 'sites'}. ${going} with work going on.` : undefined}>
      <div className="phone-only" style={{ flexDirection: 'column' }}>{newSite}</div>
      {sites.length === 0 && <p>No sites yet. Set up your first one with New site.</p>}
      <div className="two">
        {sites.map((p) => (
          <a key={p.id} className="card" href={`#/p/${p.id}`} style={{ textDecoration: 'none', color: 'inherit', gap: 10 }}>
            <span className="row" style={{ alignItems: 'flex-start' }}>
              <span className="stack" style={{ gap: 2 }}>
                <strong style={{ fontSize: 20, fontWeight: 700 }}>{p.name}</strong>
                <span className="small muted">{p.projectType === 'RENOVATION' ? 'Renovation' : 'New build'}. You’re the {roleName[p.myRole].toLowerCase()}.</span>
              </span>
              {p.status && <span className={`pill ${statusTone[p.status]}`}>{statusWord[p.status]}</span>}
            </span>
          </a>
        ))}
      </div>
      {supplies && <p><a href="#/supplier">Orders you supply</a></p>}
      <Sheet open={open} title="Set up a new site" onClose={() => setOpen(false)}>
        <NewSite sites={sites} onCreated={() => { setOpen(false); onCreated() }} />
      </Sheet>
    </Page>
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
