/** "Your sites": every project you're a member of, plus a form to record a new one. */
import { useState, type FormEvent } from 'react'
import { api, type ProjectSummary, type ProjectType } from '../api'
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
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const p = await api.createProject({
        name: name.trim(), projectType: type,
        floors: type === 'NEW_BUILD' ? Number(floors) : undefined,
        contractValue: contract ? Number(contract) : undefined,
      })
      onCreated()
      go(`/p/${p.id}`)
    })
  }

  return (
    <details className="panel">
      <summary>Record a new site</summary>
      <form className="form" onSubmit={submit}>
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
        <label>Contract value (₹)<span className="hint">Optional</span>
          <input type="number" min={0} inputMode="numeric" value={contract} onChange={(e) => setContract(e.target.value)} />
        </label>
        <button className="btn" type="submit" disabled={action.busy}>Record site</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
