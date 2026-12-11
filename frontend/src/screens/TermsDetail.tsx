/**
 * One set of payment terms (a milestone). First negotiated in rounds like an agreement; once agreed,
 * the payee asks for payment (after the linked stage is done), an owner approves or rejects, and
 * payments are recorded against it.
 */
import { useState, type FormEvent } from 'react'
import { api, type Milestone, type PaymentKind, type Role } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, milestoneStatusName, modeName, paymentModes, paymentStatusName, rupees, stageName, todayIso } from '../format'
import { ErrorText, Loading, Page, ProjectTabs } from '../ui'
import { AnswerPanel, CurrentTerms, RoundHistory, TurnLine } from '../terms'
import { personName, proofOpen, turnOf, inPlan } from '../rules'
import { Attachments } from '../attachments'
import { Select } from '../shell'

export default function TermsDetail({ projectId, role, me, milestoneId }: { projectId: number; role: Role; me: number; milestoneId: number }) {
  const { data, error, reload } = useLoad(() => Promise.all([
    api.milestone(projectId, milestoneId),
    api.milestoneRounds(projectId, milestoneId), api.members(projectId), api.stages(projectId).then(inPlan),
    api.payments(projectId, { milestoneId, sort: 'oldest', size: 200 }).catch(() => undefined),
  ]), `terms-${projectId}-${milestoneId}`)
  const action = useAction()

  if (!data) return <Loading error={error} />
  const [m, rounds, members, stages, payments] = data

  const negotiating = m.status === 'PROPOSED'
  const turn = turnOf(m, negotiating, m.payeeUserId, me, role)
  const payee = m.payeeName ?? 'the payee'
  const otherSide = m.payeeUserId === me ? 'the owner' : payee
  const ended = m.status === 'DECLINED' || m.status === 'WITHDRAWN'
  const closed = ended
    ? `${milestoneStatusName[m.status]} by ${personName(members, m.decidedBy)}, ${day(m.decidedAt)}${m.decisionNote ? `: “${m.decisionNote}”` : '.'}`
    : `Agreed in round ${m.roundNo}, ${day(m.agreedAt)}. ${milestoneStatusName[m.status]}${m.status === 'REJECTED' && m.decisionNote ? `: “${m.decisionNote}”` : ''}.`
  const act = (fn: () => Promise<unknown>) => void action.run(fn, reload)

  return (
    <Page back={{ href: `#/p/${projectId}/money?view=terms`, label: 'Payment terms' }} title={m.title}
      sub={`To ${payee}${m.stageCode ? `, when ${stageName({ stageCode: m.stageCode, floor: m.stageFloor, name: m.stageName }).toLowerCase()} is done` : ''}.`}
      tabs={<ProjectTabs projectId={projectId} role={role} current="money" />}>
      <TurnLine turn={turn} closed={closed} otherSide={otherSide} round={m.roundNo} />
      <CurrentTerms amount={m.amount} terms={m.terms}
        extra={m.stageId ? <p><a href={`#/p/${projectId}/stages/${m.stageId}`}>See the stage</a></p> : undefined} />

      <AnswerPanel key={m.roundNo} turn={turn} otherSide={otherSide} amountRequired stages={stages} after={reload}
        current={{ title: m.title, amount: String(m.amount), terms: m.terms ?? '', stageId: m.stageId ? String(m.stageId) : '', note: '' }}
        onAccept={() => api.milestoneAction(projectId, m.id, 'accept')}
        onDecline={(note) => api.milestoneAction(projectId, m.id, 'decline', note)}
        onWithdraw={(note) => api.milestoneAction(projectId, m.id, 'withdraw', note)}
        onCounter={(d) => api.counterMilestone(projectId, m.id, {
          title: d.title.trim(), amount: Number(d.amount), payeeUserId: m.payeeUserId,
          stageId: d.stageId ? Number(d.stageId) : undefined, terms: d.terms.trim() || undefined, note: d.note.trim() || undefined,
        })} />

      {!negotiating && !ended && (
        <section aria-labelledby="payment" className="stack">
          <h2 id="payment">Payment</h2>
          {m.money && (
            <dl className="figures num">
              <div><dt>Agreed</dt><dd>{rupees(m.amount)}</dd></div>
              <div><dt>Paid</dt><dd>{rupees(m.money.paid)}</dd></div>
              <div><dt>Balance</dt><dd>{rupees(m.money.balance)}</dd></div>
              <div><dt>Status</dt><dd style={{ fontSize: 18 }}>{paymentStatusName[m.money.status]}</dd></div>
            </dl>
          )}
          <Attachments projectId={projectId} me={me} title="Proof of work" files={m.attachments}
            open={proofOpen(m, me)} after={reload} hint="Add photos of the finished work before you ask for payment."
            add={(file, name) => api.addMilestoneFile(projectId, m.id, file, name)} />
          <div className="btns">
            {(m.status === 'AGREED' || m.status === 'REJECTED') && m.payeeUserId === me && (
              <button className="btn" type="button" disabled={action.busy} onClick={() => act(() => api.milestoneAction(projectId, m.id, 'request'))}>Ask for this payment</button>
            )}
            {(m.status === 'REQUESTED' || m.status === 'AGREED') && role === 'OWNER' && (
              <button className="btn" type="button" disabled={action.busy} onClick={() => act(() => api.milestoneAction(projectId, m.id, 'approve'))}>Approve payment</button>
            )}
            {m.status === 'REQUESTED' && role === 'OWNER' && (
              <button className="btn secondary" type="button" disabled={action.busy} onClick={() => act(() => api.milestoneAction(projectId, m.id, 'reject'))}>Reject request</button>
            )}
          </div>
          <ErrorText error={action.error} />
          {payments && payments.items.length > 0 && (
            <ul className="list">
              {payments.items.map((p) => (
                <li key={p.id} className="item row num"><span>{day(p.paidOn)}, {modeName(p.mode)}{p.reference ? `, ${p.reference}` : ''}</span><strong>{rupees(p.amount)}</strong></li>
              ))}
            </ul>
          )}
          {(role === 'OWNER' || m.payeeUserId === me) && m.money?.status !== 'PAID' && m.status !== 'PROPOSED'
            && <PayTerms projectId={projectId} m={m} received={role !== 'OWNER'} onSaved={reload} />}
        </section>
      )}

      <section aria-labelledby="history">
        <h2 id="history">Rounds</h2>
        <RoundHistory rounds={rounds} members={members} current={m.roundNo} />
      </section>
    </Page>
  )
}

/** Owner records money paid against agreed terms: advance before approval, final once approved. */
/** The owner records a payment; the payee (`received`) records one he got, e.g. cash on site. */
function PayTerms({ projectId, m, received, onSaved }: { projectId: number; m: Milestone; received: boolean; onSaved: () => void }) {
  const [amount, setAmount] = useState(String(m.money?.balance ?? m.amount))
  const [mode, setMode] = useState(paymentModes[0][0])
  const [on, setOn] = useState(todayIso())
  const action = useAction()
  const kind: PaymentKind = m.status !== 'APPROVED' ? 'ADVANCE' : Number(amount) >= (m.money?.balance ?? m.amount) ? 'FINAL' : 'PART'

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.recordPayment(projectId, { milestoneId: m.id, amount: Number(amount), mode, kind, paidOn: on }), onSaved)
  }
  return (
    <details>
      <summary>{received ? 'Record a payment you received' : 'Record a payment'}</summary>
      <form className="form" onSubmit={submit}>
        <div className="pair">
          <label>Amount (₹)<input type="number" min={1} step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
          <label>Paid by<Select value={mode} onChange={(v) => setMode(v)}>{paymentModes.map(([c, l]) => <option key={c} value={c}>{l}</option>)}</Select></label>
        </div>
        <label>Date<input type="date" required max={todayIso()} value={on} onChange={(e) => setOn(e.target.value)} /></label>
        <p className="small muted">Saved as {kind === 'ADVANCE' ? 'an advance' : kind === 'FINAL' ? 'the final payment' : 'a part payment'}.</p>
        <button className="btn" type="submit" disabled={action.busy}>Save payment</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
