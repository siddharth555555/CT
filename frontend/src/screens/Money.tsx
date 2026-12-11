/**
 * Money: the contract type, a paid bar and four figures, then three views: payment terms (milestones,
 * negotiated, then asked for and approved; drawn as a timeline), agreements (contracts negotiated in rounds)
 * and the ledger. Each view is a server-filtered, paged list.
 */
import { useState, type FormEvent } from 'react'
import { api, type Agreement, type ContractType, type Member, type Milestone, type Role, type Stage } from '../api'
import { go, useAction, useLoad, usePaged } from '../hooks'
import { agreementStatusName, day, milestoneStatusName, modeName, paymentModes, rupees, stageName } from '../format'
import { FilterBar, MoreButton } from '../filters'
import { filterKey, listQuery, type FilterSpec } from '../listing'
import { ErrorText, Legend, Page, ProjectTabs } from '../ui'
import { turnOf, inPlan } from '../rules'
import { Select } from '../shell'

interface Ctx { projectId: number; role: Role; me: number; query: URLSearchParams }
type View = 'agreements' | 'terms' | 'ledger'

export default function Money(ctx: Ctx) {
  const { projectId, query } = ctx
  const view = (query.get('view') as View) || 'terms'
  const people = useLoad(() => Promise.all([api.members(projectId), api.stages(projectId).then(inPlan)]), `money-people-${projectId}`)

  const segments: [View, string][] = [['terms', 'Payment terms'], ['agreements', 'Agreements'], ['ledger', 'Ledger']]
  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Money"
      tabs={<ProjectTabs projectId={projectId} role={ctx.role} current="money" />}>
      <Totals projectId={projectId} />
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

const contractText: Record<ContractType, string> = {
  LABOUR_ONLY: 'Labour only: the owner buys the material. Dealer bills show to both sides.',
  LABOUR_MATERIAL: 'Labour + material: the contractor buys the material. The owner sees what arrived and was used, not the dealer rates.',
  TURNKEY: 'Turnkey: one fixed price, all in. The contractor buys the material.',
}

/** The contract type, how much of the contract is paid (and asked), and four big figures. */
function Totals({ projectId }: { projectId: number }) {
  const { data } = useLoad(() => Promise.all([
    api.project(projectId),
    api.payments(projectId, { size: 1 }).then((p) => p.sum ?? 0).catch(() => 0),
    api.milestones(projectId, { size: 200 }).then((p) => p.items).catch(() => [] as Milestone[]),
  ]), `money-totals-${projectId}`)
  if (!data) return null
  const [project, paid, milestones] = data
  const contract = project.contractValue ?? 0
  const asked = milestones.filter((m) => m.status === 'REQUESTED').reduce((sum, m) => sum + m.amount, 0)
  const approved = milestones.filter((m) => m.status === 'APPROVED').reduce((sum, m) => sum + Math.max(m.amount - (m.money?.paid ?? 0), 0), 0)
  const paidPct = contract > 0 ? Math.min(100, Math.round((paid / contract) * 100)) : 0
  const askedPct = contract > 0 ? Math.min(100 - paidPct, Math.round(((asked + approved) / contract) * 100)) : 0
  return (
    <>
      {project.contractType && (
        <section className="panel stack">
          <span className="small muted">Contract type</span>
          <p>{contractText[project.contractType]}</p>
        </section>
      )}
      {contract > 0 && (
        <div className="stack">
          <div className="row small num"><span>Paid {paidPct}% of {rupees(contract)}</span><span className="muted">{rupees(Math.max(contract - paid, 0))} left</span></div>
          <span className="bar" aria-hidden="true"><span className="good" style={{ width: `${paidPct}%` }} /><span className="asked" style={{ width: `${askedPct}%` }} /></span>
        </div>
      )}
      <dl className="figures four num">
        <div><dt>Contract value</dt><dd>{rupees(project.contractValue) || 'Not set'}</dd></div>
        <div><dt>Paid so far</dt><dd className="good">{rupees(paid)}</dd></div>
        <div><dt>{asked > 0 || approved === 0 ? 'Payment asked' : 'Approved, to pay'}</dt><dd className={asked > 0 ? 'waiting' : ''}>{rupees(asked > 0 ? asked : approved)}</dd></div>
        <div><dt>Left after that</dt><dd>{rupees(Math.max(contract - paid - asked - approved, 0))}</dd></div>
      </dl>
    </>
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
            <Select required value={party} onChange={(v) => setParty(v)}>
              <option value="">Choose</option>
              {partyOptions(members).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </Select>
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
      <ul className="timeline card" style={{ display: 'block' }}>
        {list.items.map((m) => <TermsRow key={m.id} m={m} projectId={projectId} me={me} role={role} />)}
      </ul>
      {list.items.length > 0 && <Legend items={[['good', 'Paid'], ['amber', 'Payment asked for'], ['navy', 'Approved, to pay'], ['empty', 'Being agreed or agreed']]} />}
      <MoreButton shown={list.items.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
      {role !== 'VIEWER' && role !== 'SUPPLIER' && <ProposeTerms projectId={projectId} me={me} role={role} members={members} stages={stages} />}
    </section>
  )
}

const termsTone: Record<string, string> = { PAID: 'good', REQUESTED: 'wait', APPROVED: 'going' }

/** One payment term on the timeline: a dot (green paid, amber asked, navy approved), title and amount, status and what's next. */
function TermsRow({ m, projectId, me, role }: { m: Milestone; projectId: number; me: number; role: Role }) {
  const turn = turnOf(m, m.status === 'PROPOSED', m.payeeUserId, me, role)
  const fullyPaid = !!m.money && m.money.paid >= m.amount
  const tone = fullyPaid ? 'good' : termsTone[m.status] ?? ''
  const next = m.status === 'REQUESTED' && role === 'OWNER' ? 'Approve or reject the payment request'
    : m.status === 'AGREED' && m.payeeUserId === me ? 'You can ask for this payment'
      : turn.answering ? 'Your answer is needed' : ''
  return (
    <li>
      <span className={`tdot ${tone}`} aria-hidden="true" />
      <a className="tbody" href={`#/p/${projectId}/terms/${m.id}`}>
        <span className="row"><strong>{m.title}</strong><strong className="num">{rupees(m.amount)}</strong></span>
        <span className="row" style={{ justifyContent: 'flex-start', flexWrap: 'wrap', gap: '4px 10px', alignItems: 'center' }}>
          <span className={`pill ${tone}`}>{fullyPaid ? 'Paid' : milestoneStatusName[m.status]}</span>
          <span className="small muted">To {m.payeeName ?? 'a member'}{m.stageCode ? `, when ${stageName({ stageCode: m.stageCode, floor: m.stageFloor, name: m.stageName }).toLowerCase()} is done` : ''}. Round {m.roundNo}.
            {m.money && m.money.paid > 0 && !fullyPaid ? ` Paid ${rupees(m.money.paid)}.` : ''}
            {m.attachments.length > 0 ? ` ${m.attachments.length} proof photo${m.attachments.length === 1 ? '' : 's'}.` : ''}</span>
        </span>
        {next && <span className="small waiting">{next}</span>}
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
              <Select required value={payee} onChange={(v) => setPayee(v)}>
                <option value="">Choose</option>
                {partyOptions(members).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
              </Select>
            </label>
          )}
        </div>
        <label>When this stage is done<span className="hint">Optional</span>
          <Select value={stageId} onChange={(v) => setStageId(v)}>
            <option value="">Not tied to a stage</option>
            {stages.map((s) => <option key={s.id} value={s.id}>{stageName(s)}</option>)}
          </Select>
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
        <ul className="list card plain" style={{ display: 'block', paddingTop: 4, paddingBottom: 4 }}>
          {list.items.map((p) => (
            <li key={p.id}>
              <a className="item" href={p.orderId ? `#/p/${projectId}/orders/${p.orderId}` : `#/p/${projectId}/terms/${p.milestoneId}`}>
                <span>
                  <strong>{p.orderId ? `Order ${p.orderId}` : 'Payment terms'}</strong>
                  <span className="small muted num">{[day(p.paidOn), modeName(p.mode), p.kind.charAt(0) + p.kind.slice(1).toLowerCase(), p.reference].filter(Boolean).join(' · ')}</span>
                </span>
                <strong className="num">{rupees(p.amount)}</strong>
              </a>
            </li>
          ))}
        </ul>
      )}
      <MoreButton shown={list.items.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
    </section>
  )
}
