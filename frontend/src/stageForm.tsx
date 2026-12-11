/**
 * The owner's or site lead's form to add a stage of the site's own, or change a stage's name, who does
 * it, who checks it and its wait. A DONE stage only takes a new name (the backend refuses the rest).
 */
import { useState, type FormEvent } from 'react'
import { api, type Role, type Stage } from './api'
import { useAction } from './hooks'
import { floorName, roleName, stageName } from './format'
import { ErrorText } from './ui'
import { Select, Sheet } from './shell'

/** Who can do or check a stage: people who work on the site (never a viewer or supplier). */
const workRoles: Role[] = ['CONTRACTOR', 'OWNER', 'ENGINEER', 'ARCHITECT', 'SUPERVISOR']

/**
 * Add (no `stage`): also asks which floor and where it goes, after any stage but Handover.
 * Edit (`stage` given): name, roles and wait only; use Arrange on the stage list to move it.
 */
export function StageSheet({ projectId, open, onClose, onSaved, stage, plan }: {
  projectId: number; open: boolean; onClose: () => void; onSaved: (s: Stage) => void; stage?: Stage; plan: Stage[]
}) {
  return (
    <Sheet open={open} title={stage ? 'Edit stage' : 'Add a stage'} tag={stage ? stageName(stage) : 'Only for this site'} onClose={onClose}>
      {open && <StageForm projectId={projectId} stage={stage} plan={plan} onSaved={onSaved} />}
    </Sheet>
  )
}

function StageForm({ projectId, stage, plan, onSaved }: { projectId: number; stage?: Stage; plan: Stage[]; onSaved: (s: Stage) => void }) {
  const choices = plan.filter((s) => s.stageCode !== 'HANDOVER')
  const floors = [...new Set(plan.filter((s) => s.floor != null).map((s) => s.floor as number))].sort((a, b) => a - b)
  const [name, setName] = useState(stage ? stageName({ ...stage, floor: null }) : '')
  const [role, setRole] = useState<Role>(stage?.role ?? 'CONTRACTOR')
  const [checker, setChecker] = useState<string>(stage?.signoffRole ?? '')
  const [wait, setWait] = useState(String(stage?.waitDays ?? 0))
  const [floor, setFloor] = useState('')
  const [after, setAfter] = useState(String(choices.at(-1)?.id ?? ''))
  const action = useAction()
  const done = stage?.status === 'DONE'

  const submit = (e: FormEvent) => {
    e.preventDefault()
    const body = { name: name.trim(), role, signoffRole: (checker || undefined) as Role | undefined, waitDays: Number(wait) }
    void action.run(async () => onSaved(stage
      ? await api.editStage(projectId, stage.id, body)
      : await api.addStage(projectId, { ...body, floor: floor === '' ? undefined : Number(floor), afterStageId: after === '' ? undefined : Number(after) })))
  }

  return (
    <form className="form" onSubmit={submit}>
      <label>Name<input required maxLength={80} value={name} onChange={(e) => setName(e.target.value)} placeholder="Borewell, compound wall…" /></label>
      {done && <p className="small muted">This stage is done, so only its name can change.</p>}
      <label>Done by
        <Select value={role} disabled={done} onChange={(v) => setRole(v as Role)}>
          {workRoles.map((r) => <option key={r} value={r}>{roleName[r]}</option>)}
        </Select>
      </label>
      <div className="pair">
        <label>Checked by
          <Select value={checker} disabled={done} onChange={setChecker}>
            <option value="">No check</option>
            {workRoles.map((r) => <option key={r} value={r}>{roleName[r]}</option>)}
          </Select>
        </label>
        <label>Wait days<span className="hint">e.g. curing</span>
          <input type="number" min={0} max={60} required disabled={done} value={wait} onChange={(e) => setWait(e.target.value)} />
        </label>
      </div>
      {!stage && (
        <>
          {floors.length > 0 && (
            <label>Floor
              <Select value={floor} onChange={setFloor}>
                <option value="">Whole site</option>
                {floors.map((f) => <option key={f} value={f}>{floorName(f).replace(/^./, (c) => c.toUpperCase())}</option>)}
              </Select>
            </label>
          )}
          <label>Comes after
            <Select value={after} onChange={setAfter}>
              <option value="">At the very start</option>
              {choices.map((s) => <option key={s.id} value={s.id}>{stageName(s)}</option>)}
            </Select>
          </label>
        </>
      )}
      <ErrorText error={action.error} />
      <button className="btn" type="submit" disabled={action.busy}>{stage ? 'Save' : 'Add stage'}</button>
    </form>
  )
}
