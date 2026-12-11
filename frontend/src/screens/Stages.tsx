/**
 * The full stage plan, grouped by phase, in build order. The plan is short (about 25 rows), so it is
 * filtered in the browser: search, status, phase, floor, "mine" and "late" (past its planned end).
 */
import { api, type Role, type Stage, type StagePhase } from '../api'
import { useLoad } from '../hooks'
import { day, floorName, phaseName, roleName, stageName, todayIso } from '../format'
import { FilterBar } from '../filters'
import { matches, type FilterSpec } from '../listing'
import { Loading, Page, ProjectTabs } from '../ui'
import { readyOn } from '../rules'

const phases: StagePhase[] = ['PLANNING', 'STRUCTURE', 'FINISHING', 'HANDOVER']

/** Past its planned end and not done yet. */
const isLate = (s: Stage) => s.status !== 'DONE' && !!s.plannedEnd && s.plannedEnd < todayIso()

export default function Stages({ projectId, role, query }: { projectId: number; role: Role; me: number; query: URLSearchParams }) {
  const { data, error } = useLoad(() => api.stages(projectId), `stages-${projectId}`)
  if (!data) return <Loading error={error} />
  const done = data.filter((s) => s.status === 'DONE').length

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
      </div>
      {going && (
        <a className="now" href={`#/p/${projectId}/stages/${going.id}`} style={{ textDecoration: 'none', color: 'inherit' }}>
          <span><span className="small" style={{ fontWeight: 700, letterSpacing: '.4px' }}>IN PROGRESS</span>
            <strong style={{ fontSize: 20 }}>{stageName(going)}</strong>
            <span>Started {day(going.startedOn)}.{goingReady ? ` Can be marked done from ${day(goingReady)}.` : ''}{going.signoffRole ? ` Needs the ${roleName[going.signoffRole].toLowerCase()}’s check.` : ''}</span></span>
        </a>
      )}
      <FilterBar spec={spec} query={query} noun="stages" total={shown.length} />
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
    </Page>
  )
}
