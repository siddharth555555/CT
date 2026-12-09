/** The full stage plan, grouped by phase, in build order. */
import { api, type Role, type StagePhase } from '../api'
import { useLoad } from '../hooks'
import { day, phaseName, roleName, stageName } from '../format'
import { Loading, Page, ProjectTabs } from '../ui'
import { readyOn } from '../rules'

const phases: StagePhase[] = ['PLANNING', 'STRUCTURE', 'FINISHING', 'HANDOVER']

export default function Stages({ projectId }: { projectId: number; role: Role; me: number }) {
  const { data, error } = useLoad(() => api.stages(projectId), `stages-${projectId}`)
  if (!data) return <Loading error={error} />
  const done = data.filter((s) => s.status === 'DONE').length

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Stages" sub={`${done} of ${data.length} done`}
      tabs={<ProjectTabs projectId={projectId} current="stages" />}>
      {phases.map((phase) => {
        const stages = data.filter((s) => s.phase === phase)
        if (stages.length === 0) return null
        return (
          <section key={phase} aria-labelledby={`ph-${phase}`}>
            <h2 id={`ph-${phase}`}>{phaseName[phase]}</h2>
            <ul className="list">
              {stages.map((s) => {
                const ready = readyOn(s)
                const state = s.status === 'DONE' ? `Done ${day(s.completedOn)}`
                  : s.status === 'IN_PROGRESS' ? (ready ? `Started ${day(s.startedOn)}, ready ${day(ready)}` : `Started ${day(s.startedOn)}`)
                    : 'Not started'
                return (
                  <li key={s.id}>
                    <a className="item" href={`#/p/${projectId}/stages/${s.id}`} style={{ justifyContent: 'space-between' }}>
                      <span>
                        <strong>{stageName(s)}</strong>
                        <span className="small muted">{roleName[s.role]}{s.signoffRole ? `, checked by ${roleName[s.signoffRole].toLowerCase()}` : ''}</span>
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
