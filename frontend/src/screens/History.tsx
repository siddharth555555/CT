/**
 * The project's history (F05), for the owner: every change anyone made, newest first, with who and when.
 * Nothing in it can be edited or deleted; a correction shows up as a new entry.
 */
import { api, type AuditEvent, type AuditTarget, type Role } from '../api'
import { usePaged } from '../hooks'
import { FilterBar, MoreButton } from '../filters'
import { filterKey, listQuery, type FilterSpec } from '../listing'
import { auditActionName, auditTargetName, dayTime } from '../format'
import { ErrorText, Page, ProjectTabs } from '../ui'

const targets: AuditTarget[] = ['PROJECT', 'MEMBER', 'SUPPLIER', 'STAGE', 'MILESTONE', 'AGREEMENT', 'ORDER',
  'DELIVERY', 'ORDER_LINE', 'PAYMENT', 'DAILY_LOG', 'ATTACHMENT']

const spec: FilterSpec = {
  search: 'Search details or a record no.',
  statuses: targets.map((t) => ({ value: t, label: auditTargetName[t] })),
  statusKey: 'target',
  dates: 'Changed', sort: true,
}

/** Where an entry's record can be opened, if it has a page of its own. */
function linkOf(projectId: number, e: AuditEvent): string | undefined {
  const base = `#/p/${projectId}`
  switch (e.target) {
    case 'ORDER': return `${base}/orders/${e.targetId}`
    case 'STAGE': return `${base}/stages/${e.targetId}`
    case 'MILESTONE': return `${base}/terms/${e.targetId}`
    case 'AGREEMENT': return `${base}/agreements/${e.targetId}`
    default: return undefined
  }
}

export default function History({ projectId, role, query }: { projectId: number; role: Role; me: number; query: URLSearchParams }) {
  const list = usePaged((page) => api.history(projectId, { ...listQuery(spec, query), page }),
    `history-${projectId}-${filterKey(spec, query)}`)

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="History"
      sub="Every change on this site, who made it and when. Entries can’t be changed or deleted."
      tabs={<ProjectTabs projectId={projectId} role={role} current="history" />}>
      <FilterBar spec={spec} query={query} noun="changes" total={list.total} loading={list.loading} />
      <ErrorText error={list.error} />
      {list.items.length === 0 ? (list.loading ? null : <p className="muted" style={{ marginTop: 12 }}>No changes match.</p>) : (
        <ul className="list" style={{ marginTop: 12 }}>
          {list.items.map((e) => {
            const href = linkOf(projectId, e)
            const what = `${auditTargetName[e.target]} ${e.targetId} ${auditActionName(e.action)}`
            return (
              <li key={e.id} className="item">
                <span>
                  <strong>{href ? <a href={href}>{what}</a> : what}</strong>
                  {e.detail && <span className="small num" style={{ display: 'block', overflowWrap: 'anywhere' }}>{e.detail}</span>}
                  <span className="small muted">{e.byName ?? 'System'}, {dayTime(e.at)}</span>
                </span>
              </li>
            )
          })}
        </ul>
      )}
      <MoreButton shown={list.items.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
    </Page>
  )
}
