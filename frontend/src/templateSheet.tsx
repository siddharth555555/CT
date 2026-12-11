/**
 * Stage plan templates: save this site's plan under a name, and rename or delete the templates you saved.
 * A template is picked when setting up a new site (Sites, New site). Sites built from one never change
 * when it is renamed or deleted.
 */
import { useState, type FormEvent } from 'react'
import { api, type StageTemplate } from './api'
import { useAction, useLoad } from './hooks'
import { ErrorText } from './ui'
import { Sheet } from './shell'

export function TemplateSheet({ projectId, open, onClose }: { projectId: number; open: boolean; onClose: () => void }) {
  return (
    <Sheet open={open} title="Stage templates" tag="Yours, for your next sites" onClose={onClose}>
      {open && <Templates projectId={projectId} />}
    </Sheet>
  )
}

function Templates({ projectId }: { projectId: number }) {
  const { data, error, reload } = useLoad(() => api.myTemplates(), 'templates')
  const [name, setName] = useState('')
  const [saved, setSaved] = useState<string>()
  const action = useAction()

  const save = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const t = await api.saveTemplate(projectId, name.trim())
      setSaved(t.name)
      setName('')
    }, reload)
  }

  return (
    <div className="stack">
      <form className="form" onSubmit={save}>
        <label>Save this site’s stages as a template
          <span className="hint">Your own stages, names, checks, order and removed stages are kept. Dates and progress are not.</span>
          <input required maxLength={80} value={name} onChange={(e) => setName(e.target.value)} placeholder="2-floor house, my way" />
        </label>
        <button className="btn" type="submit" disabled={action.busy}>Save as template</button>
        {saved && <p className="small" role="status">Saved “{saved}”. Pick it under Stages when you set up a new site.</p>}
        <ErrorText error={action.error} />
      </form>
      <ErrorText error={error} />
      {data && data.length > 0 && (
        <ul className="list">
          {data.map((t) => <TemplateRow key={t.name} template={t} onChanged={reload} />)}
        </ul>
      )}
      {data && data.length === 0 && <p className="small muted">You haven’t saved a template yet.</p>}
    </div>
  )
}

function TemplateRow({ template, onChanged }: { template: StageTemplate; onChanged: () => void }) {
  const [renaming, setRenaming] = useState(false)
  const [sure, setSure] = useState(false)
  const [name, setName] = useState(template.name)
  const action = useAction()
  const kind = template.projectType === 'RENOVATION' ? 'Renovation' : 'New build'

  if (renaming) {
    return (
      <li className="item">
        <form className="form" style={{ flex: 1 }} onSubmit={(e) => {
          e.preventDefault()
          void action.run(() => api.renameTemplate(template.name, name.trim()), () => { setRenaming(false); onChanged() })
        }}>
          <label>New name<input required maxLength={80} value={name} onChange={(e) => setName(e.target.value)} /></label>
          <div className="btns">
            <button className="btn" type="submit" disabled={action.busy}>Rename</button>
            <button className="btn secondary" type="button" onClick={() => setRenaming(false)}>Cancel</button>
          </div>
          <ErrorText error={action.error} />
        </form>
      </li>
    )
  }
  return (
    <li className="item">
      <span><strong>{template.name}</strong><span className="small muted">{kind} · {template.stages} stages</span>
        <ErrorText error={action.error} /></span>
      <div style={{ display: 'flex', gap: 6, flex: '0 0 auto' }}>
        <button className="btn quiet small-btn" type="button" onClick={() => setRenaming(true)}>Rename</button>
        <button className="btn quiet small-btn" type="button" disabled={action.busy}
          onClick={() => sure ? void action.run(() => api.deleteTemplate(template.name), onChanged) : setSure(true)}>
          {sure ? 'Sure? Delete' : 'Delete'}</button>
      </div>
    </li>
  )
}
