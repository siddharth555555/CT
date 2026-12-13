/** Reviews buyers left after a delivery. The supplier can reply once to each; the reply shows on their page. */
import { useState } from 'react'
import { api, type Review } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, stars } from '../format'
import { ErrorText, Loading, Page } from '../ui'

export default function SupplierReviews() {
  const { data, error, reload } = useLoad(api.supplierReviews, 'sup-reviews')
  if (!data) return <Loading error={error} />
  const avg = data.length ? data.reduce((a, r) => a + r.rating, 0) / data.length : null
  return (
    <Page title="Reviews" sub={data.length ? `${stars(avg)} from ${data.length} ${data.length === 1 ? 'review' : 'reviews'}.` : undefined}>
      {data.length === 0 ? <p className="muted">No reviews yet. Buyers can review an order once something was delivered.</p> : (
        <ul className="list">{data.map((r) => <ReviewRow key={r.id} r={r} onSaved={reload} />)}</ul>
      )}
    </Page>
  )
}

function ReviewRow({ r, onSaved }: { r: Review; onSaved: () => void }) {
  const [reply, setReply] = useState('')
  const action = useAction()
  return (
    <li style={{ padding: '12px 0' }} className="stack">
      <span className="num">{stars(r.rating)} <span className="small muted">{r.projectName}, order {r.orderId}, {day(r.at)}</span></span>
      {r.comment && <p>{r.comment}</p>}
      {r.reply ? <p className="small muted">Your reply: {r.reply}</p> : (
        <form className="form" onSubmit={(e) => { e.preventDefault(); void action.run(() => api.replyReview(r.id, reply.trim()), onSaved) }}>
          <label>Reply<span className="hint">Once only; buyers see it on your page</span><input required maxLength={300} value={reply} onChange={(e) => setReply(e.target.value)} /></label>
          <button className="btn small-btn" type="submit" disabled={action.busy}>Send reply</button>
          <ErrorText error={action.error} />
        </form>
      )}
    </li>
  )
}
