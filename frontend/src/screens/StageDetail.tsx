/**
 * One stage: who does it, who checks it, its gates (sign-off, wait days), photos of the work and
 * linked payment terms.
 * Buttons follow the backend rules; the backend still decides and its error is shown if it refuses.
 * The owner or site lead (`edit`) can also change the stage, remove it from the plan, or bring it back.
 */
import { useState } from 'react'
import { api, type Role } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, milestoneStatusName, roleName, rupees, stageName, todayIso } from '../format'
import { ErrorText, Loading, Page, ProjectTabs } from '../ui'
import { readyOn, stageFilesOpen } from '../rules'
import { Attachments } from '../attachments'
import { StageSheet } from '../stageForm'
import { inPlan } from '../rules'

export default function StageDetail({ projectId, role, me, stageId, edit, onChanged }: {
  projectId: number; role: Role; me: number; stageId: number; edit: boolean; onChanged: () => void
}) {
  const [editing, setEditing] = useState(false)
  const { data, error, reload } = useLoad(
    () => Promise.all([api.stages(projectId), api.milestones(projectId, { size: 200 }).then((p) => p.items)]), `stage-${projectId}-${stageId}`)
  const action = useAction()

  if (!data) return <Loading error={error} />
  const [stages, milestones] = data
  const s = stages.find((x) => x.id === stageId)
  if (!s) return <Loading error="This stage isn’t in the plan any more." />

  const ready = readyOn(s)
  const waitOver = !ready || ready <= todayIso()
  const signedOff = !s.signoffRole || !!s.signedOffAt
  const mine = role === 'OWNER' || role === s.role
  const linked = milestones.filter((m) => m.stageId === s.id)
  // Handover done completes the site, so the site list (with its status) reloads too.
  const act = (fn: () => Promise<unknown>) => void action.run(fn, () => { reload(); onChanged() })

  return (
    <Page back={{ href: `#/p/${projectId}/stages`, label: 'All stages' }} title={stageName(s)}
      sub={`Done by the ${roleName[s.role].toLowerCase()}${s.signoffRole ? `, checked by the ${roleName[s.signoffRole].toLowerCase()}` : ''}.`}
      tabs={<ProjectTabs projectId={projectId} role={role} current="stages" />}>
      <section className="panel stack" aria-label="Status">
        <p style={{ fontSize: 20, fontWeight: 600 }}>
          {s.status === 'DONE' ? `Done on ${day(s.completedOn)}` : s.status === 'IN_PROGRESS' ? `In progress since ${day(s.startedOn)}`
            : s.status === 'SKIPPED' ? 'Not needed on this site' : 'Not started'}
        </p>
        {s.status === 'SKIPPED' && <p className="small muted">Removed from the plan. It doesn’t count towards progress.</p>}
        {s.status === 'IN_PROGRESS' && (
          <ul className="list" style={{ marginTop: 8 }}>
            {s.signoffRole && (
              <li className="item"><span aria-hidden="true" className={s.signedOffAt ? 'dot' : 'dot wait'} style={s.signedOffAt ? { background: 'var(--green)' } : undefined} />
                <span>{s.signedOffAt ? `Checked by the ${roleName[s.signoffRole].toLowerCase()} on ${day(s.signedOffAt)}` : `Waiting for the ${roleName[s.signoffRole].toLowerCase()} to check the work`}</span></li>
            )}
            {ready && (
              <li className="item"><span aria-hidden="true" className={waitOver ? 'dot' : 'dot wait'} style={waitOver ? { background: 'var(--green)' } : undefined} />
                <span className="num">{waitOver ? `Wait of ${s.waitDays} days is over` : `Needs ${s.waitDays} days before it’s done (curing). Ready on ${day(ready)}.`}</span></li>
            )}
          </ul>
        )}
        {(s.plannedStart || s.plannedEnd) && <p className="small muted">Planned {day(s.plannedStart)} to {day(s.plannedEnd)}</p>}

        <div className="btns">
          {s.status === 'NOT_STARTED' && mine && (
            <button className="btn" type="button" disabled={action.busy} onClick={() => act(() => api.setStageStatus(projectId, s.id, 'IN_PROGRESS'))}>Start this stage</button>
          )}
          {s.status === 'IN_PROGRESS' && s.signoffRole === role && !s.signedOffAt && (
            <button className="btn" type="button" disabled={action.busy} onClick={() => act(() => api.signOff(projectId, s.id))}>Sign off the work</button>
          )}
          {s.status === 'IN_PROGRESS' && mine && (
            <button className="btn" type="button" disabled={action.busy || !waitOver || !signedOff} onClick={() => act(() => api.setStageStatus(projectId, s.id, 'DONE'))}>Mark done</button>
          )}
          {s.status === 'DONE' && mine && (
            <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.setStageStatus(projectId, s.id, 'IN_PROGRESS'))}>Reopen</button>
          )}
        </div>
        {edit && (
          <div className="btns">
            {s.status !== 'SKIPPED' && <button className="btn secondary" type="button" onClick={() => setEditing(true)}>Edit stage</button>}
            {s.status === 'NOT_STARTED' && s.stageCode !== 'HANDOVER' && (
              <button className="btn quiet" type="button" disabled={action.busy} onClick={() => act(() => api.removeStage(projectId, s.id))}>Remove from plan</button>
            )}
            {s.status === 'SKIPPED' && (
              <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.restoreStage(projectId, s.id))}>Bring back</button>
            )}
          </div>
        )}
        <ErrorText error={action.error} />
      </section>
      <StageSheet projectId={projectId} open={editing} stage={s} plan={inPlan(stages)} onClose={() => setEditing(false)}
        onSaved={() => { setEditing(false); reload() }} />

      <section aria-labelledby="photos">
        <h2 id="photos">Photos</h2>
        {s.attachments.length === 0 && !stageFilesOpen(role, s) && <p className="muted">No photos.</p>}
        <Attachments projectId={projectId} me={me} title={s.signoffRole ? 'Photos for the check' : 'Photos of the work'}
          files={s.attachments} open={stageFilesOpen(role, s)} after={reload}
          hint={s.signoffRole ? `Show the ${roleName[s.signoffRole].toLowerCase()} the work before it’s covered up.` : 'Show the work as it stands.'}
          add={(file, name) => api.addStageFile(projectId, s.id, file, name)} />
      </section>

      <section aria-labelledby="pay">
        <h2 id="pay">Payment tied to this stage</h2>
        {linked.length === 0 ? <p className="muted">None. Terms can be linked to a stage on the Money tab.</p> : (
          <ul className="list">
            {linked.map((m) => (
              <li key={m.id}><a className="item" href={`#/p/${projectId}/money`}><span><strong>{m.title}</strong>
                <span className="small muted num">{rupees(m.amount)} to {m.payeeName}. {milestoneStatusName[m.status]}.</span></span></a></li>
            ))}
          </ul>
        )}
      </section>
    </Page>
  )
}
