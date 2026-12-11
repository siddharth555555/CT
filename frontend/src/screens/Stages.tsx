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

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Stages" sub={`${done} of ${data.length} done`}
      tabs={<ProjectTabs projectId={projectId} role={role} current="stages" />}>
      <FilterBar spec={spec} query={query} noun="stages" total={shown.length} />
      {shown.length === 0 && <p className="muted">No stages match.</p>}
      {phases.map((phase) => {
        const stages = shown.filter((s) => s.phase === phase)
        if (stages.length === 0) return null
        return (
          <section key={phase} aria-labelledby={`ph-${phase}`}>
            <h2 id={`ph-${phase}`}>{phaseName[phase]}</h2>
            <ul className="list">
              {stages.map((s) => {
                const ready = readyOn(s)
                const state = s.status === 'DONE' ? `Done ${day(s.completedOn)}`
                  : s.status === 'IN_PROGRESS' ? (ready ? `Started ${day(s.startedOn)}, ready ${day(ready)}` : `Started ${day(s.startedOn)}`)
                    : s.plannedStart ? `Planned ${day(s.plannedStart)}` : 'Not started'
                return (
                  <li key={s.id}>
                    <a className="item" href={`#/p/${projectId}/stages/${s.id}`} style={{ justifyContent: 'space-between' }}>
                      <span>
                        <strong>{stageName(s)}</strong>
                        <span className="small muted">{roleName[s.role]}{s.signoffRole ? `, checked by ${roleName[s.signoffRole].toLowerCase()}` : ''}</span>
                        {isLate(s) && <span className="small waiting" style={{ display: 'block' }}>Late: planned to finish {day(s.plannedEnd)}</span>}
                      </span>
                      <span className={`small num ${s.status === 'DONE' ? 'good' : s.status === 'IN_PROGRESS' ? 'waiting' : 'muted'}`} style={{ textAlign: 'right' }}>{state}</span>
                    </a>
                  </li>
                )
              })}
            </ul>
          </section>
        )
      })}
    </Page>
  )
}
