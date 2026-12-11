/**
 * One agreement: whose turn it is, the current terms, your answer (accept, suggest changes, decline,
 * withdraw) and every round with what changed.
 */
import { api, type Role } from '../api'
import { useLoad } from '../hooks'
import { agreementStatusName, day } from '../format'
import { Loading, Page, ProjectTabs } from '../ui'
import { AnswerPanel, CurrentTerms, RoundHistory, TurnLine } from '../terms'
import { personName, turnOf } from '../rules'

export default function AgreementDetail({ projectId, role, me, agreementId }: { projectId: number; role: Role; me: number; agreementId: number }) {
  const { data, error, reload } = useLoad(() => Promise.all([
    api.agreement(projectId, agreementId), api.agreementRounds(projectId, agreementId), api.members(projectId),
  ]), `agreement-${projectId}-${agreementId}`)

  if (!data) return <Loading error={error} />
  const [a, rounds, members] = data
  const turn = turnOf(a, a.status === 'PROPOSED', a.partyUserId, me, role)
  const party = a.partyName ?? 'the other party'
  const otherSide = a.partyUserId === me ? 'the owner' : party
  const closed = a.status === 'AGREED' ? `Agreed in round ${a.roundNo} by ${personName(members, a.agreedBy)}, ${day(a.agreedAt)}. These terms are final.`
    : `${agreementStatusName[a.status]} by ${personName(members, a.decidedBy)}, ${day(a.decidedAt)}${a.decisionNote ? `: “${a.decisionNote}”` : '.'}`

  return (
    <Page back={{ href: `#/p/${projectId}/money?view=agreements`, label: 'Agreements' }} title={a.title}
      sub={`Between the owner and ${party}. Proposed ${day(a.createdAt)}.`}
      tabs={<ProjectTabs projectId={projectId} role={role} current="money" />}>
      <TurnLine turn={turn} closed={closed} otherSide={otherSide} round={a.roundNo} />
      <CurrentTerms amount={a.amount} terms={a.terms} />
      <AnswerPanel key={a.roundNo} turn={turn} otherSide={otherSide} amountRequired={false} after={reload}
        current={{ title: a.title, amount: a.amount != null ? String(a.amount) : '', terms: a.terms ?? '', stageId: '', note: '' }}
        onAccept={() => api.agreementAction(projectId, a.id, 'accept')}
        onDecline={(note) => api.agreementAction(projectId, a.id, 'decline', note)}
        onWithdraw={(note) => api.agreementAction(projectId, a.id, 'withdraw', note)}
        onCounter={(d) => api.counterAgreement(projectId, a.id, {
          title: d.title.trim(), terms: d.terms, amount: d.amount ? Number(d.amount) : undefined, note: d.note.trim() || undefined,
        })} />
      <section aria-labelledby="history">
        <h2 id="history">Rounds</h2>
        <RoundHistory rounds={rounds} members={members} current={a.roundNo} />
      </section>
    </Page>
  )
}
