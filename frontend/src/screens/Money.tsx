/**
 * Payment terms (milestones) and the ledger. Terms are agreed between the owner and the payee:
 * one side proposes, the other agrees or declines; the payee asks when the work is done and an owner
 * approves or rejects. Payments against terms are recorded here; order payments on the order.
 */
import { useState, type FormEvent } from 'react'
import { api, type Member, type Milestone, type Role, type Stage } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, milestoneStatusName, modeName, paymentModes, rupees, stageName, todayIso } from '../format'
import { ErrorText, Loading, Page, ProjectTabs } from '../ui'
import { canAnswerTerms } from '../rules'

interface Ctx { projectId: number; role: Role; me: number }

export default function Money({ projectId, role, me }: Ctx) {
  const { data, error, reload } = useLoad(() => Promise.all([
    api.milestones(projectId), api.payments(projectId).catch(() => []), api.members(projectId), api.stages(projectId),
  ]), `money-${projectId}`)

  if (!data) return <Loading error={error} />
  const [milestones, payments, members, stages] = data
  const total = payments.reduce((sum, p) => sum + p.amount, 0)

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Money" sub={`${rupees(total)} paid so far`}
      tabs={<ProjectTabs projectId={projectId} current="money" />}>
      <section aria-labelledby="terms">
        <h2 id="terms">Payment terms</h2>
        {milestones.length === 0 && <p className="muted">No terms yet. Terms are proposed by one side and agreed by the other.</p>}
        <div className="stack" style={{ gap: 12 }}>
          {milestones.map((m) => <Terms key={m.id} projectId={projectId} m={m} me={me} role={role} onChanged={reload} />)}
        </div>
        {role !== 'VIEWER' && role !== 'SUPPLIER' && <Propose projectId={projectId} me={me} role={role} members={members} stages={stages} onSaved={reload} />}
      </section>

      <section aria-labelledby="ledger">
        <h2 id="ledger">Ledger</h2>
        {payments.length === 0 ? <p className="muted">No payments recorded.</p> : (
          <div className="table-box">
            <table className="t num">
              <thead><tr><th scope="col">Date</th><th scope="col">For</th><th scope="col">Mode</th><th scope="col" className="r">Amount</th></tr></thead>
              <tbody>
                {payments.map((p) => (
                  <tr key={p.id}><td>{day(p.paidOn)}</td>
                    <td>{p.orderId ? <a href={`#/p/${projectId}/orders/${p.orderId}`}>Order {p.orderId}</a> : milestones.find((m) => m.id === p.milestoneId)?.title}</td>
                    <td>{modeName(p.mode)}</td><td className="r">{rupees(p.amount)}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </Page>
  )
}

function Terms({ projectId, m, me, role, onChanged }: { projectId: number; m: Milestone; me: number; role: Role; onChanged: () => void }) {
  const action = useAction()
  const act = (a: 'accept' | 'decline' | 'request' | 'approve' | 'reject') => void action.run(() => api.milestoneAction(projectId, m.id, a), onChanged)
  const answer = m.status === 'PROPOSED' && canAnswerTerms(m, me, role)
  const payable = m.status !== 'PROPOSED' && m.status !== 'DECLINED' && m.money?.status !== 'PAID'

  return (
    <article className={`panel stack ${answer || (m.status === 'REQUESTED' && role === 'OWNER') ? 'callout' : ''}`}>
      <div className="row"><h3>{m.title}</h3><span className="num" style={{ fontWeight: 600 }}>{rupees(m.amount)}</span></div>
      <p className="small muted">To {m.payeeName}{m.stageCode ? `, when ${stageName({ stageCode: m.stageCode, floor: m.stageFloor }).toLowerCase()} is done` : ''}.</p>
      <p className={`small ${m.status === 'PROPOSED' || m.status === 'REQUESTED' ? 'waiting' : m.status === 'APPROVED' ? 'good' : ''}`}>
        {milestoneStatusName[m.status]}{m.money && m.money.paid > 0 ? `. Paid ${rupees(m.money.paid)} of ${rupees(m.amount)}` : ''}{m.decisionNote ? `. Note: ${m.decisionNote}` : ''}
      </p>
      {answer && (
        <div className="btns">
          <button className="btn" type="button" disabled={action.busy} onClick={() => act('accept')}>Agree to terms</button>
          <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act('decline')}>Decline</button>
        </div>
      )}
      {m.status === 'AGREED' && m.payeeUserId === me && (
        <button className="btn" type="button" disabled={action.busy} onClick={() => act('request')}>Ask for this payment</button>
      )}
      {m.status === 'REQUESTED' && role === 'OWNER' && (
        <div className="btns">
          <button className="btn" type="button" disabled={action.busy} onClick={() => act('approve')}>Approve</button>
          <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act('reject')}>Reject</button>
        </div>
      )}
      <ErrorText error={action.error} />
      {payable && role === 'OWNER' && <PayTerms projectId={projectId} m={m} onSaved={onChanged} />}
    </article>
  )
}

/** Owner records money paid against agreed terms (advance before approval, final once approved). */
function PayTerms({ projectId, m, onSaved }: { projectId: number; m: Milestone; onSaved: () => void }) {
  const [amount, setAmount] = useState(String(m.money?.balance ?? m.amount))
  const [mode, setMode] = useState(paymentModes[0][0])
  const action = useAction()
  const kind = m.status !== 'APPROVED' ? 'ADVANCE' : Number(amount) >= (m.money?.balance ?? m.amount) ? 'FINAL' : 'PART'

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.recordPayment(projectId, { milestoneId: m.id, amount: Number(amount), mode, kind, paidOn: todayIso() }), onSaved)
  }
  return (
    <details>
      <summary>Record a payment</summary>
      <form className="form" onSubmit={submit}>
        <div className="pair">
          <label>Amount (₹)<input type="number" min={1} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
          <label>Paid by<select value={mode} onChange={(e) => setMode(e.target.value)}>{paymentModes.map(([c, l]) => <option key={c} value={c}>{l}</option>)}</select></label>
        </div>
        <button className="btn" type="submit" disabled={action.busy}>Save payment</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}

/** Propose terms. An owner picks the payee; anyone else proposes terms for themselves. */
function Propose({ projectId, me, role, members, stages, onSaved }: {
  projectId: number; me: number; role: Role; members: Member[]; stages: Stage[]; onSaved: () => void
}) {
  const payees = members.filter((m) => m.role !== 'OWNER' && m.role !== 'VIEWER')
  const [title, setTitle] = useState('')
  const [amount, setAmount] = useState('')
  const [payee, setPayee] = useState<number | ''>(role === 'OWNER' ? '' : me)
  const [stageId, setStageId] = useState<number | ''>('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (payee === '') return
    void action.run(() => api.proposeMilestone(projectId, { title: title.trim(), amount: Number(amount), payeeUserId: payee, stageId: stageId === '' ? undefined : stageId }),
      () => { setTitle(''); setAmount(''); setStageId(''); onSaved() })
  }

  return (
    <details className="panel" style={{ marginTop: 12 }}>
      <summary>Propose payment terms</summary>
      <form className="form" onSubmit={submit}>
        <label>What for<input required maxLength={200} value={title} onChange={(e) => setTitle(e.target.value)} placeholder="Ground-floor slab" /></label>
        <div className="pair">
          <label>Amount (₹)<input type="number" min={1} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
          {role === 'OWNER' && (
            <label>Paid to
              <select required value={payee} onChange={(e) => setPayee(e.target.value ? Number(e.target.value) : '')}>
                <option value="">Choose</option>
                {payees.map((m) => <option key={m.userId} value={m.userId}>{m.name ?? m.phone}</option>)}
              </select>
            </label>
          )}
        </div>
        <label>When this stage is done<span className="hint">Optional</span>
          <select value={stageId} onChange={(e) => setStageId(e.target.value ? Number(e.target.value) : '')}>
            <option value="">Not tied to a stage</option>
            {stages.map((s) => <option key={s.id} value={s.id}>{stageName(s)}</option>)}
          </select>
        </label>
        <button className="btn" type="submit" disabled={action.busy}>Send to the other side</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
