/**
 * Shared UI for anything negotiated in rounds (agreements and payment terms): whose turn it is, the
 * round history with what changed, and the answer controls (accept, decline, send changes, withdraw).
 * The backend checks every rule again; its message shows next to the button.
 */
import { useState, type FormEvent, type ReactNode } from 'react'
import type { Member, Stage, TermsRound } from './api'
import { useAction } from './hooks'
import { day, rupees, stageName } from './format'
import { diffLines, personName, type Turn } from './rules'
import { ErrorText } from './ui'
import { Select } from './shell'

/**
 * One-line state for cards and the detail header. `closed` is what to say once the negotiation is
 * over, e.g. "Agreed in round 3" or "Declined".
 */
export function TurnLine({ turn, closed, otherSide, round }: { turn: Turn; closed: string; otherSide: string; round: number }) {
  if (!turn.open) return <p className="turn done">{closed}</p>
  if (turn.answering) return <p className="turn mine"><strong>Your answer is needed</strong> on round {round}.</p>
  if (turn.sending) return <p className="turn">You sent round {round}. Waiting for {otherSide}.</p>
  return <p className="turn">Round {round}, waiting for {otherSide}.</p>
}

// ---------- history ----------

function Diff({ before, after }: { before: string; after: string }) {
  return (
    <div className="diff" aria-label="Changes to the terms text">
      {diffLines(before, after).map((l, k) => l.kind === 'add' ? <ins key={k}>{l.text || ' '}</ins>
        : l.kind === 'del' ? <del key={k}>{l.text || ' '}</del>
          : <span key={k} style={{ display: 'block' }}>{l.text || ' '}</span>)}
    </div>
  )
}

/** Every round, newest first, each showing what changed from the round before. */
export function RoundHistory({ rounds, members, current }: { rounds: TermsRound[]; members: Member[]; current: number }) {
  const ordered = [...rounds].reverse()
  return (
    <ol className="rounds" reversed aria-label="Rounds, newest first">
      {ordered.map((r) => {
        const prev = rounds.find((x) => x.roundNo === r.roundNo - 1)
        const changes: string[] = []
        if (prev && prev.title !== r.title) changes.push(`Title: “${r.title}” (was “${prev.title}”)`)
        if (prev && prev.amount !== r.amount) changes.push(`Amount: ${rupees(r.amount) || 'none'} (was ${rupees(prev.amount) || 'none'})`)
        if (prev && prev.stageId !== r.stageId) {
          const now = r.stageCode ? stageName({ stageCode: r.stageCode, floor: r.stageFloor, name: r.stageName }) : 'not tied to a stage'
          changes.push(`Paid when: ${now.toLowerCase()}`)
        }
        const textChanged = prev && (prev.terms ?? '') !== (r.terms ?? '')
        return (
          <li key={r.id} className={r.roundNo === current ? 'current' : undefined}>
            <h3>Round {r.roundNo}{r.roundNo === 1 ? ', proposal' : ', changes sent back'}</h3>
            <p className="who">{personName(members, r.proposedBy)}, {day(r.sentAt)}</p>
            {r.note && <p className="note">“{r.note}”</p>}
            {prev ? (
              <>
                {changes.length > 0 && <ul className="changes num">{changes.map((c) => <li key={c}>{c}</li>)}</ul>}
                {textChanged && <Diff before={prev.terms ?? ''} after={r.terms ?? ''} />}
                {!changes.length && !textChanged && <p className="small muted">No changes to the terms.</p>}
              </>
            ) : (
              <ul className="changes num">
                <li>{r.title}{r.amount != null ? `, ${rupees(r.amount)}` : ''}</li>
                {r.stageCode && <li>Paid when {stageName({ stageCode: r.stageCode, floor: r.stageFloor, name: r.stageName }).toLowerCase()} is done</li>}
              </ul>
            )}
          </li>
        )
      })}
    </ol>
  )
}

// ---------- answering ----------

export interface TermsDraft { title: string; amount: string; terms: string; stageId: string; note: string }

/**
 * Accept / decline / send changes / withdraw for the current round. `onCounter` gets the edited
 * draft; `withStage` and `amountRequired` adapt the form to payment terms vs agreements.
 */
export function AnswerPanel({ turn, current, onAccept, onDecline, onWithdraw, onCounter, stages, amountRequired, otherSide, after }: {
  turn: Turn
  current: TermsDraft
  onAccept: () => Promise<unknown>
  onDecline: (note?: string) => Promise<unknown>
  onWithdraw: (note?: string) => Promise<unknown>
  onCounter: (draft: TermsDraft) => Promise<unknown>
  stages?: Stage[]
  amountRequired: boolean
  otherSide: string
  after: () => void
}) {
  const [mode, setMode] = useState<'none' | 'changes' | 'decline' | 'withdraw'>('none')
  const [draft, setDraft] = useState<TermsDraft>({ ...current, note: '' })
  const [note, setNote] = useState('')
  const action = useAction()
  const done = () => { setMode('none'); setNote(''); after() }

  if (!turn.answering && !turn.sending) return null

  const submitChanges = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => onCounter(draft), done)
  }
  const submitNote = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => (mode === 'decline' ? onDecline(note.trim() || undefined) : onWithdraw(note.trim() || undefined)), done)
  }

  return (
    <section className="panel callout stack" aria-label="Your answer">
      {turn.answering && mode === 'none' && (
        <>
          <p>Accepting makes these terms final for both sides. To change anything, send your changes back to {otherSide}.</p>
          <div className="btns">
            <button className="btn" type="button" disabled={action.busy} onClick={() => void action.run(onAccept, done)}>Accept terms</button>
            <button className="btn quiet" type="button" onClick={() => { setDraft({ ...current, note: '' }); setMode('changes') }}>Suggest changes</button>
          </div>
          <button className="link-button" type="button" onClick={() => setMode('decline')}>Decline</button>
        </>
      )}
      {turn.sending && mode === 'none' && (
        <>
          <p>Waiting for {otherSide} to answer. You can take this round back until they do.</p>
          <button className="btn secondary" type="button" onClick={() => setMode('withdraw')}>Withdraw</button>
        </>
      )}

      {mode === 'changes' && (
        <form className="form" onSubmit={submitChanges}>
          <h3>Your changes (next round)</h3>
          <label>Title<input required maxLength={200} value={draft.title} onChange={(e) => setDraft({ ...draft, title: e.target.value })} /></label>
          <label>Amount (₹){!amountRequired && <span className="hint">Optional</span>}
            <input type="number" min={1} step="any" required={amountRequired} value={draft.amount} onChange={(e) => setDraft({ ...draft, amount: e.target.value })} />
          </label>
          {stages && (
            <label>Paid when this stage is done<span className="hint">Optional</span>
              <Select value={draft.stageId} onChange={(v) => setDraft({ ...draft, stageId: v })}>
                <option value="">Not tied to a stage</option>
                {stages.map((s) => <option key={s.id} value={s.id}>{stageName(s)}</option>)}
              </Select>
            </label>
          )}
          <label>Terms<span className="hint">Edit the text; the other side sees each changed line.</span>
            <textarea required={!stages} maxLength={10000} value={draft.terms} onChange={(e) => setDraft({ ...draft, terms: e.target.value })} />
          </label>
          <label>What changed and why<span className="hint">Optional, shown with this round</span>
            <input maxLength={500} value={draft.note} onChange={(e) => setDraft({ ...draft, note: e.target.value })} />
          </label>
          <div className="btns">
            <button className="btn" type="submit" disabled={action.busy}>Send changes</button>
            <button className="btn secondary" type="button" onClick={() => setMode('none')}>Cancel</button>
          </div>
        </form>
      )}

      {(mode === 'decline' || mode === 'withdraw') && (
        <form className="form" onSubmit={submitNote}>
          <p>{mode === 'decline' ? 'Declining ends this negotiation. A new proposal can be made later.' : 'Withdrawing ends this negotiation.'}</p>
          <label>Reason<span className="hint">Optional</span><input maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} /></label>
          <div className="btns">
            <button className="btn" type="submit" disabled={action.busy}>{mode === 'decline' ? 'Decline' : 'Withdraw'}</button>
            <button className="btn secondary" type="button" onClick={() => setMode('none')}>Keep it</button>
          </div>
        </form>
      )}
      <ErrorText error={action.error} />
    </section>
  )
}

/** The current terms, as a readable block. */
export function CurrentTerms({ amount, terms, extra }: { amount: number | null; terms: string | null; extra?: ReactNode }) {
  return (
    <section aria-labelledby="current-terms" className="stack">
      <h2 id="current-terms">Current terms</h2>
      {amount != null && <p className="num" style={{ fontSize: 28, fontStretch: '75%', fontWeight: 700 }}>{rupees(amount)}</p>}
      {extra}
      {terms ? <p className="terms-text">{terms}</p> : <p className="muted">No terms text.</p>}
    </section>
  )
}
