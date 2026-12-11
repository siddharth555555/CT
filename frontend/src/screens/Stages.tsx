/**
 * The full stage plan, grouped by phase, in build order. The plan is short (about 25 rows), so it is
 * filtered in the browser: search, status, phase, floor, "mine" and "late" (past its planned end).
 *
 * The owner or site lead (`edit`) fits the plan to the job: add a stage, Arrange (move up or down,
 * remove), and bring back removed stages. Removed stages are SKIPPED in the backend and count nowhere.
 */
import { useState } from 'react'
import { api, type Role, type Stage, type StagePhase } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, floorName, phaseName, roleName, stageName, todayIso } from '../format'
import { FilterBar } from '../filters'
import { matches, type FilterSpec } from '../listing'
import { ErrorText, Legend, Loading, Page, ProjectTabs } from '../ui'
import { inPlan, readyOn } from '../rules'
import { Icon } from '../shell'
import { StageSheet } from '../stageForm'
import { TemplateSheet } from '../templateSheet'

const phases: StagePhase[] = ['PLANNING', 'STRUCTURE', 'FINISHING', 'HANDOVER']

/** Past its planned end and not done yet. */
const isLate = (s: Stage) => s.status !== 'DONE' && !!s.plannedEnd && s.plannedEnd < todayIso()

export default function Stages({ projectId, role, query, edit }: {
  projectId: number; role: Role; me: number; query: URLSearchParams; edit: boolean
}) {
  const { data: all, error, reload } = useLoad(() => api.stages(projectId), `stages-${projectId}`)
  const [adding, setAdding] = useState(false)
  const [arranging, setArranging] = useState(false)
  const [templates, setTemplates] = useState(false)
  const project = useLoad(() => api.project(projectId), `project-${projectId}`)
  const planName = project.data?.planName
  const action = useAction()
  if (!all) return <Loading error={error} />
  const data = inPlan(all)
  const skipped = all.filter((s) => s.status === 'SKIPPED')
  const done = data.filter((s) => s.status === 'DONE').length
  const act = (fn: () => Promise<unknown>) => void action.run(fn, reload)

  const floors = [...new Set(data.filter((s) => s.floor != null).map((s) => s.floor as number))].sort((a, b) => a - b)
  const spec: FilterSpec = {
    search: 'Search stages',
    toggles: [{ key: 'mine', label: 'Mine' }, { key: 'late', label: 'Late' }],
    statuses: [{ value: 'NOT_STARTED', label: 'Not started' }, { value: 'IN_PROGRESS', label: 'In progress' }, { value: 'DONE', label: 'Done' }],
    selects: [
      { key: 'phase', label: 'Phase', options: phases.map((p) => ({ value: p, label: phaseName[p] })) },
      ...(floors.length ? [{ key: 'floor', label: 'Floor', options: floors.map((f) => ({ value: String(f), label: floorName(f) })) }] : []),
    ],
  }
  const wanted = new Set((query.get('status') ?? '').split(',').filter(Boolean))
  const shown = data.filter((s) => matches(stageName(s), query.get('q'))
    && (!wanted.size || wanted.has(s.status))
    && (!query.get('phase') || s.phase === query.get('phase'))
    && (!query.get('floor') || String(s.floor) === query.get('floor'))
    && (query.get('mine') !== 'true' || s.role === role || s.signoffRole === role)
    && (query.get('late') !== 'true' || isLate(s)))

  const going = data.find((s) => s.status === 'IN_PROGRESS')
  const goingReady = going && readyOn(going)
  const pct = data.length ? Math.round((done / data.length) * 100) : 0

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Stages"
      tabs={<ProjectTabs projectId={projectId} role={role} current="stages" />}>
      <div className="stack">
        <span className="num">{done} of {data.length} stages done</span>
        <span className="bar" aria-hidden="true"><span className="good" style={{ width: `${pct}%` }} /></span>
        {planName && <span className="small muted">Set up from: {planName === 'Standard' ? 'the standard plan' : planName === 'Empty' ? 'an empty plan' : planName}</span>}
      </div>
      {edit && (
        <div className="btns">
          <button className="btn secondary" type="button" onClick={() => setAdding(true)}><Icon name="plus" />Add a stage</button>
          <button className="btn secondary" type="button" aria-pressed={arranging} onClick={() => setArranging(!arranging)}>
            {arranging ? 'Done arranging' : 'Arrange or remove'}</button>
          <button className="btn quiet" type="button" onClick={() => setTemplates(true)}>Save as template</button>
        </div>
      )}
      {edit && <TemplateSheet projectId={projectId} open={templates} onClose={() => setTemplates(false)} />}
      <StageSheet projectId={projectId} open={adding} plan={data} onClose={() => setAdding(false)} onSaved={() => { setAdding(false); reload() }} />
      <ErrorText error={action.error} />
      {arranging ? <Arrange stages={data} busy={action.busy}
        move={(s, way) => act(() => api.moveStage(projectId, s.id, way))}
        remove={(s) => act(() => api.removeStage(projectId, s.id))} /> : <>
      {going && (
        <a className="now" href={`#/p/${projectId}/stages/${going.id}`} style={{ textDecoration: 'none', color: 'inherit' }}>
          <span><span className="small" style={{ fontWeight: 700, letterSpacing: '.4px' }}>IN PROGRESS</span>
            <strong style={{ fontSize: 20 }}>{stageName(going)}</strong>
            <span>Started {day(going.startedOn)}.{goingReady ? ` Can be marked done from ${day(goingReady)}.` : ''}{going.signoffRole ? ` Needs the ${roleName[going.signoffRole].toLowerCase()}’s check.` : ''}</span></span>
        </a>
      )}
      <FilterBar spec={spec} query={query} noun="stages" total={shown.length} />
      <Legend items={[['good', 'Done'], ['going', 'In progress'], ['empty', 'Not started'], ['wait', 'Late (past its planned end)']]} />
      {shown.length === 0 && <p className="muted">No stages match.</p>}
      <div className="two">
        {phases.map((phase) => {
          const stages = shown.filter((s) => s.phase === phase)
          if (stages.length === 0) return null
          const all = data.filter((s) => s.phase === phase)
          return (
            <section key={phase} className="card" aria-labelledby={`ph-${phase}`}>
              <div className="head"><h2 id={`ph-${phase}`}>{phaseName[phase]}</h2>
                <span className="aside num">{all.filter((s) => s.status === 'DONE').length} of {all.length} done</span></div>
              <ul className="list">
                {stages.map((s) => {
                  const ready = readyOn(s)
                  const when = s.status === 'DONE' ? `Done ${day(s.completedOn)}`
                    : s.status === 'IN_PROGRESS' ? (ready ? `Started ${day(s.startedOn)}, ready ${day(ready)}` : `Started ${day(s.startedOn)}`)
                      : s.plannedStart ? `Planned ${day(s.plannedStart)}` : ''
                  const [tone, word] = s.status === 'DONE' ? ['good', 'Done'] : s.status === 'IN_PROGRESS' ? ['going', 'In progress'] : ['', 'Not started']
                  return (
                    <li key={s.id}>
                      <a className="item" href={`#/p/${projectId}/stages/${s.id}`}>
                        <span>
                          <strong>{stageName(s)}</strong>
                          <span className="small muted">{[when, `${roleName[s.role]}${s.signoffRole ? `, checked by ${roleName[s.signoffRole].toLowerCase()}` : ''}`].filter(Boolean).join(' · ')}</span>
                          {isLate(s) && <span className="small waiting">Late: planned to finish {day(s.plannedEnd)}</span>}
                        </span>
                        <span className={`pill ${tone}`}>{word}</span>
                      </a>
                    </li>
                  )
                })}
              </ul>
            </section>
          )
        })}
      </div>
      </>}
      {skipped.length > 0 && (
        <section className="card" aria-labelledby="skipped">
          <div className="head"><h2 id="skipped">Not needed on this site</h2><span className="aside num">{skipped.length}</span></div>
          <ul className="list">
            {skipped.map((s) => (
              <li key={s.id} className="item">
                <span><strong>{stageName(s)}</strong><span className="small muted">{phaseName[s.phase]} · removed from the plan</span></span>
                {edit && <button className="btn quiet small-btn" type="button" disabled={action.busy}
                  onClick={() => act(() => api.restoreStage(projectId, s.id))}>Bring back</button>}
              </li>
            ))}
          </ul>
        </section>
      )}
    </Page>
  )
}

/**
 * The plan as one list in build order, each row with move up / down and, for a stage not started,
 * remove. Handover stays last, so it has no buttons.
 */
function Arrange({ stages, busy, move, remove }: {
  stages: Stage[]; busy: boolean; move: (s: Stage, way: 'up' | 'down') => void; remove: (s: Stage) => void
}) {
  return (
    <section className="card" aria-labelledby="arrange">
      <div className="head"><h2 id="arrange">Arrange the plan</h2><span className="aside small muted">Removed stages can be brought back</span></div>
      <ol className="list arrange">
        {stages.map((s, i) => {
          const last = s.stageCode === 'HANDOVER'
          const name = stageName(s)
          return (
            <li key={s.id} className="item">
              <span><strong>{name}</strong><span className="small muted">{phaseName[s.phase]} · {roleName[s.role]}</span></span>
              {!last && (
                <div className="row-btns">
                  <button type="button" className="icon-btn" aria-label={`Move ${name} up`} disabled={busy || i === 0} onClick={() => move(s, 'up')}><Icon name="up" /></button>
                  <button type="button" className="icon-btn" aria-label={`Move ${name} down`} disabled={busy || stages[i + 1]?.stageCode === 'HANDOVER'} onClick={() => move(s, 'down')}><Icon name="chevron" /></button>
                  {s.status === 'NOT_STARTED' && <button type="button" className="btn quiet small-btn" disabled={busy} onClick={() => remove(s)}>Remove</button>}
                </div>
              )}
            </li>
          )
        })}
      </ol>
    </section>
  )
}
