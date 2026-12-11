/** "Your sites": every project you're a member of, plus a form to record a new one. */
import { useState, type FormEvent } from 'react'
import { api, type ContractType, type ProjectSummary, type ProjectType } from '../api'
import { go, useAction } from '../hooks'
import { roleName } from '../format'
import { ErrorText, Page } from '../ui'

export default function Sites({ projects, onCreated }: { projects: ProjectSummary[]; onCreated: () => void }) {
  const sites = projects.filter((p) => p.myRole !== 'SUPPLIER')
  const supplies = projects.length > sites.length

  return (
    <Page title="Your sites" sub={sites.length ? `${sites.length} ${sites.length === 1 ? 'site' : 'sites'}` : undefined}>
      {sites.length === 0 && <p>No sites yet. Record your first one below.</p>}
      <ul className="list">
        {sites.map((p) => (
          <li key={p.id}>
            <a className="item" href={`#/p/${p.id}`}>
              <span>
                <strong>{p.name}</strong>
                <span className="small muted">
                  {p.projectType === 'RENOVATION' ? 'Renovation' : 'New build'}, {p.status === 'PLANNING' ? 'planning' : p.status === 'ACTIVE' ? 'work going on' : p.status?.toLowerCase().replace('_', ' ')}. You’re the {roleName[p.myRole].toLowerCase()}.
                </span>
              </span>
            </a>
          </li>
        ))}
      </ul>
      {supplies && <p><a href="#/supplier">Orders you supply</a></p>}
      <NewSite onCreated={onCreated} />
    </Page>
  )
}

function NewSite({ onCreated }: { onCreated: () => void }) {
  const [name, setName] = useState('')
  const [type, setType] = useState<ProjectType>('NEW_BUILD')
  const [floors, setFloors] = useState('2')
  const [contract, setContract] = useState('')
  const [contractType, setContractType] = useState<ContractType>('LABOUR_ONLY')
  const [as, setAs] = useState<'OWNER' | 'CONTRACTOR'>('OWNER')
  const [ownerPhone, setOwnerPhone] = useState('')
  const [ownerName, setOwnerName] = useState('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const p = await api.createProject({
        name: name.trim(), projectType: type,
        floors: type === 'NEW_BUILD' ? Number(floors) : undefined,
        contractValue: contract ? Number(contract) : undefined, contractType, myRole: as,
        ...(as === 'CONTRACTOR' && ownerPhone.trim() ? { ownerPhone: ownerPhone.trim(), ownerName: ownerName.trim() || undefined } : {}),
      })
      onCreated()
      go(`/p/${p.id}`)
    })
  }

  return (
    <details className="panel">
      <summary>Record a new site</summary>
      <form className="form" onSubmit={submit}>
        <label>I am the
          <select value={as} onChange={(e) => setAs(e.target.value as 'OWNER' | 'CONTRACTOR')}>
            <option value="OWNER">Owner of this house</option>
            <option value="CONTRACTOR">Contractor building it</option>
          </select>
        </label>
        <label>Name<input required maxLength={200} value={name} onChange={(e) => setName(e.target.value)} placeholder="Sharma house" /></label>
        <div className="pair">
          <label>Type
            <select value={type} onChange={(e) => setType(e.target.value as ProjectType)}>
              <option value="NEW_BUILD">New build</option>
              <option value="RENOVATION">Renovation</option>
            </select>
          </label>
          {type === 'NEW_BUILD' && (
            <label>Floors<span className="hint">Ground = 1</span>
              <input type="number" min={1} max={50} required value={floors} onChange={(e) => setFloors(e.target.value)} />
            </label>
          )}
        </div>
        <label>Contract
          <select value={contractType} onChange={(e) => setContractType(e.target.value as ContractType)}>
            <option value="LABOUR_ONLY">Labour only (owner buys material)</option>
            <option value="LABOUR_MATERIAL">Labour and material</option>
            <option value="TURNKEY">Turnkey (fixed price, all in)</option>
          </select>
        </label>
        {as === 'CONTRACTOR' && (
          <div className="pair">
            <label>Owner’s mobile<span className="hint">Optional. They get an invite.</span>
              <input type="tel" value={ownerPhone} onChange={(e) => setOwnerPhone(e.target.value)} />
            </label>
            <label>Owner’s name<input maxLength={120} value={ownerName} onChange={(e) => setOwnerName(e.target.value)} /></label>
          </div>
        )}
        <label>Contract value (₹)<span className="hint">Optional</span>
          <input type="number" min={0} inputMode="numeric" value={contract} onChange={(e) => setContract(e.target.value)} />
        </label>
        <button className="btn" type="submit" disabled={action.busy}>Record site</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
