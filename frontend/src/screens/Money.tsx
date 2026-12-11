/**
 * Money, in three views: agreements (contracts negotiated in rounds), payment terms (milestones, also
 * negotiated, then asked for and approved) and the ledger. Each view is a server-filtered, paged list.
 */
import { useState, type FormEvent } from 'react'
import { api, type Agreement, type Member, type Milestone, type Role, type Stage } from '../api'
import { go, useAction, useLoad, usePaged } from '../hooks'
import { agreementStatusName, day, milestoneStatusName, modeName, paymentModes, rupees, stageName } from '../format'
import { FilterBar, MoreButton } from '../filters'
import { filterKey, listQuery, type FilterSpec } from '../listing'
import { ErrorText, Page, ProjectTabs } from '../ui'
import { turnOf } from '../rules'

interface Ctx { projectId: number; role: Role; me: number; query: URLSearchParams }
type View = 'agreements' | 'terms' | 'ledger'

export default function Money(ctx: Ctx) {
  const { projectId, query } = ctx
  const view = (query.get('view') as View) || 'agreements'
  const people = useLoad(() => Promise.all([api.members(projectId), api.stages(projectId)]), `money-people-${projectId}`)

  const segments: [View, string][] = [['agreements', 'Agreements'], ['terms', 'Payment terms'], ['ledger', 'Ledger']]
  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Money"
      tabs={<ProjectTabs projectId={projectId} role={ctx.role} current="money" />}>
      <nav className="segments" aria-label="Money views">
        {segments.map(([key, label]) => (
          <a key={key} href={`#/p/${projectId}/money?view=${key}`} aria-current={key === view ? 'page' : undefined}>{label}</a>
        ))}
      </nav>
      {!people.data ? <InlineLoading error={people.error} /> : view === 'ledger' ? <Ledger {...ctx} />
        : view === 'terms' ? <TermsList {...ctx} members={people.data[0]} stages={people.data[1]} />
          : <Agreements {...ctx} members={people.data[0]} />}
    </Page>
  )
}

function InlineLoading({ error }: { error?: string }) {
  return error ? <ErrorText error={error} /> : <p className="muted" aria-live="polite">Loading…</p>
}

/** Members who can be the other side of terms: anyone working on the site except owners and viewers. */
const partyOptions = (members: Member[]) =>
  members.filter((m) => m.role !== 'OWNER' && m.role !== 'VIEWER').map((m) => ({ value: String(m.userId), label: m.name ?? m.phone }))

// ---------- agreements ----------

function Agreements({ projectId, role, me, query, members }: Ctx & { members: Member[] }) {
  const spec: FilterSpec = {
    search: 'Search title or terms',
    toggles: [{ key: 'waiting', label: 'Waiting for me' }],
    statuses: (['PROPOSED', 'AGREED', 'DECLINED', 'WITHDRAWN'] as const).map((v) => ({ value: v, label: agreementStatusName[v] })),
    selects: [{ key: 'partyUserId', label: 'With', options: partyOptions(members) }],
    dates: 'Proposed', sort: true,
  }
  const list = usePaged((page) => api.agreements(projectId, { ...listQuery(spec, query), page }), `ag-${projectId}-${filterKey(spec, query)}`)

  return (
    <section aria-label="Agreements" className="stack" style={{ gap: 14 }}>
      <FilterBar spec={spec} query={query} noun="agreements" total={list.total} loading={list.loading} />
      <ErrorText error={list.error} />
      {!list.loading && list.items.length === 0 && <p className="muted">No agreements match.</p>}
      <ul className="list">
        {list.items.map((a) => <AgreementRow key={a.id} a={a} projectId={projectId} me={me} role={role} />)}
      </ul>
      <MoreButton shown={list.items.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
      {role !== 'VIEWER' && role !== 'SUPPLIER' && <ProposeAgreement projectId={projectId} me={me} role={role} members={members} />}
    </section>
  )
}

function AgreementRow({ a, projectId, me, role }: { a: Agreement; projectId: number; me: number; role: Role }) {
  const turn = turnOf(a, a.status === 'PROPOSED', a.partyUserId, me, role)
  return (
    <li>
      <a className="item" href={`#/p/${projectId}/agreements/${a.id}`} style={{ justifyContent: 'space-between' }}>
        <span>
          <strong>{a.title}</strong>
          <span className="small muted">With {a.partyName ?? 'a member'}. Round {a.roundNo}, proposed {day(a.createdAt)}.</span>
          {turn.answering && <span className="small waiting" style={{ display: 'block' }}>Your answer is needed</span>}
        </span>
        <span className="small num" style={{ textAlign: 'right' }}>
          {agreementStatusName[a.status]}{a.amount != null && <><br />{rupees(a.amount)}</>}
        </span>
      </a>
    </li>
  )
}

/** Round 1 of an agreement. An owner chooses the other party; anyone else proposes with the owner. */
function ProposeAgreement({ projectId, me, role, members }: { projectId: number; me: number; role: Role; members: Member[] }) {
  const [party, setParty] = useState(role === 'OWNER' ? '' : String(me))
  const [title, setTitle] = useState('')
  const [amount, setAmount] = useState('')
  const [terms, setTerms] = useState('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const a = await api.proposeAgreement(projectId, { partyUserId: Number(party), title: title.trim(), terms, amount: amount ? Number(amount) : undefined })
      go(`/p/${projectId}/agreements/${a.id}`)
    })
  }

  return (
    <details className="panel">
      <summary>Propose an agreement</summary>
      <form className="form" onSubmit={submit}>
        {role === 'OWNER' && (
          <label>With
            <select required value={party} onChange={(e) => setParty(e.target.value)}>
              <option value="">Choose</option>
              {partyOptions(members).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
        )}
        <label>Title<input required maxLength={200} value={title} onChange={(e) => setTitle(e.target.value)} placeholder="Civil work, labour and material" /></label>
        <label>Total value (₹)<span className="hint">Optional</span>
          <input type="number" min={1} step="any" value={amount} onChange={(e) => setAmount(e.target.value)} />
        </label>
        <label>Terms<span className="hint">Scope, materials, timeline, penalties. One point per line reads best.</span>
          <textarea required maxLength={10000} value={terms} onChange={(e) => setTerms(e.target.value)} />
        </label>
        <button className="btn" type="submit" disabled={action.busy}>Send to the other side</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

// ---------- payment terms ----------

function TermsList({ projectId, role, me, query, members, stages }: Ctx & { members: Member[]; stages: Stage[] }) {
  const spec: FilterSpec = {
    search: 'Search title or terms',
    toggles: [{ key: 'waiting', label: 'Waiting for me' }],
    statuses: (['PROPOSED', 'AGREED', 'REQUESTED', 'APPROVED', 'REJECTED', 'DECLINED', 'WITHDRAWN'] as const)
      .map((v) => ({ value: v, label: milestoneStatusName[v] })),
    selects: [{ key: 'payeeUserId', label: 'Paid to', options: partyOptions(members) }],
    dates: 'Proposed', sort: true,
  }
  const list = usePaged((page) => api.milestones(projectId, { ...listQuery(spec, query), page }), `ms-${projectId}-${filterKey(spec, query)}`)

  return (
    <section aria-label="Payment terms" className="stack" style={{ gap: 14 }}>
      <FilterBar spec={spec} query={query} noun="payment terms" total={list.total} loading={list.loading} />
      <ErrorText error={list.error} />
      {!list.loading && list.items.length === 0 && <p className="muted">No payment terms match.</p>}
      <ul className="list">
        {list.items.map((m) => <TermsRow key={m.id} m={m} projectId={projectId} me={me} role={role} />)}
      </ul>
      <MoreButton shown={list.items.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
      {role !== 'VIEWER' && role !== 'SUPPLIER' && <ProposeTerms projectId={projectId} me={me} role={role} members={members} stages={stages} />}
    </section>
  )
}

function TermsRow({ m, projectId, me, role }: { m: Milestone; projectId: number; me: number; role: Role }) {
  const turn = turnOf(m, m.status === 'PROPOSED', m.payeeUserId, me, role)
  const next = m.status === 'REQUESTED' && role === 'OWNER' ? 'Approve or reject the payment request'
    : m.status === 'AGREED' && m.payeeUserId === me ? 'You can ask for this payment'
      : turn.answering ? 'Your answer is needed' : ''
  return (
    <li>
      <a className="item" href={`#/p/${projectId}/terms/${m.id}`} style={{ justifyContent: 'space-between' }}>
        <span>
          <strong>{m.title}</strong>
          <span className="small muted">To {m.payeeName ?? 'a member'}{m.stageCode ? `, when ${stageName({ stageCode: m.stageCode, floor: m.stageFloor }).toLowerCase()} is done` : ''}. Round {m.roundNo}.</span>
          {next && <span className="small waiting" style={{ display: 'block' }}>{next}</span>}
        </span>
        <span className="small num" style={{ textAlign: 'right' }}>
          {rupees(m.amount)}<br />{milestoneStatusName[m.status]}
          {m.money && m.money.paid > 0 ? <><br />Paid {rupees(m.money.paid)}</> : null}
        </span>
      </a>
    </li>
  )
}

/** Round 1 of payment terms. An owner picks the payee; anyone else proposes terms for themselves. */
function ProposeTerms({ projectId, me, role, members, stages }: { projectId: number; me: number; role: Role; members: Member[]; stages: Stage[] }) {
  const [payee, setPayee] = useState(role === 'OWNER' ? '' : String(me))
  const [title, setTitle] = useState('')
  const [amount, setAmount] = useState('')
  const [stageId, setStageId] = useState('')
  const [terms, setTerms] = useState('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const m = await api.proposeMilestone(projectId, {
        title: title.trim(), amount: Number(amount), payeeUserId: Number(payee),
        stageId: stageId ? Number(stageId) : undefined, terms: terms.trim() || undefined,
      })
      go(`/p/${projectId}/terms/${m.id}`)
    })
  }

  return (
    <details className="panel">
      <summary>Propose payment terms</summary>
      <form className="form" onSubmit={submit}>
        <label>What for<input required maxLength={200} value={title} onChange={(e) => setTitle(e.target.value)} placeholder="Ground-floor slab" /></label>
        <div className="pair">
          <label>Amount (₹)<input type="number" min={1} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
          {role === 'OWNER' && (
            <label>Paid to
              <select required value={payee} onChange={(e) => setPayee(e.target.value)}>
                <option value="">Choose</option>
                {partyOptions(members).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
              </select>
            </label>
          )}
        </div>
        <label>When this stage is done<span className="hint">Optional</span>
          <select value={stageId} onChange={(e) => setStageId(e.target.value)}>
            <option value="">Not tied to a stage</option>
            {stages.map((s) => <option key={s.id} value={s.id}>{stageName(s)}</option>)}
          </select>
        </label>
        <label>Terms<span className="hint">Optional: what the payment covers, conditions</span>
          <textarea maxLength={10000} value={terms} onChange={(e) => setTerms(e.target.value)} style={{ minHeight: 100 }} />
        </label>
        <button className="btn" type="submit" disabled={action.busy}>Send to the other side</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

// ---------- ledger ----------

function Ledger({ projectId, query }: Ctx) {
  const spec: FilterSpec = {
    search: 'Search reference, note or order no.',
    statuses: [{ value: 'ADVANCE', label: 'Advance' }, { value: 'PART', label: 'Part' }, { value: 'FINAL', label: 'Final' }],
    statusKey: 'kind',
    selects: [{ key: 'mode', label: 'Paid by', options: paymentModes.map(([value, label]) => ({ value, label })) }],
    dates: 'Paid', sort: true,
  }
  const list = usePaged((page) => api.payments(projectId, { ...listQuery(spec, query), page }), `pay-${projectId}-${filterKey(spec, query)}`)

  return (
    <section aria-label="Ledger" className="stack" style={{ gap: 14 }}>
      <FilterBar spec={spec} query={query} noun="payments" total={list.total} sum={list.sum} loading={list.loading} />
      <ErrorText error={list.error} />
      {!list.loading && list.items.length === 0 ? <p className="muted">No payments match.</p> : (
        <div className="table-box">
          <table className="t num">
            <thead><tr><th scope="col">Date</th><th scope="col">For</th><th scope="col">Mode</th><th scope="col">Kind</th><th scope="col" className="r">Amount</th></tr></thead>
            <tbody>
              {list.items.map((p) => (
                <tr key={p.id}><td>{day(p.paidOn)}</td>
                  <td>{p.orderId ? <a href={`#/p/${projectId}/orders/${p.orderId}`}>Order {p.orderId}</a>
                    : <a href={`#/p/${projectId}/terms/${p.milestoneId}`}>Payment terms</a>}
                    {p.reference && <span className="small muted" style={{ display: 'block' }}>{p.reference}</span>}</td>
                  <td>{modeName(p.mode)}</td><td>{p.kind.charAt(0) + p.kind.slice(1).toLowerCase()}</td><td className="r">{rupees(p.amount)}</td></tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <MoreButton shown={list.items.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
    </section>
  )
}
