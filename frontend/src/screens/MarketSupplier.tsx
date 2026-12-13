/**
 * One dealer's page as a buyer sees it: about, where they deliver, their rate list and reviews. "Add to
 * site" puts them on one of your sites so you can order; their phone shows once they're on one of your
 * sites. "Report" flags a fake or wrong page to CT.
 */
import { useState, type FormEvent } from 'react'
import { api } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, rupees, stars, unitName, qty } from '../format'
import { ErrorText, Loading, Page } from '../ui'
import { Sheet } from '../shell'

export default function MarketSupplier({ supplierId }: { supplierId: number }) {
  const { data: s, error, reload } = useLoad(() => api.marketSupplier(supplierId), `market-${supplierId}`)
  const action = useAction()
  const [report, setReport] = useState(false)
  const [done, setDone] = useState<string>()

  if (!s) return <Loading error={error} />
  return (
    <Page back={{ href: '#/market', label: 'Find suppliers' }} title={s.businessName}
      sub={<>{[s.city, stars(s.rating) + (s.reviewCount ? ` from ${s.reviewCount} ${s.reviewCount === 1 ? 'review' : 'reviews'}` : '')].filter(Boolean).join('. ')}.</>}>
      <section className="card stack">
        {s.about && <p>{s.about}</p>}
        <dl className="figures num">
          <div><dt>Delivers to</dt><dd style={{ fontSize: 17 }}>{s.citywide ? `All of ${s.city ?? 'the city'}` : s.pincodes.join(', ') || 'Not given'}</dd></div>
          <div><dt>Usual delivery</dt><dd style={{ fontSize: 17 }}>{s.leadTimeDays != null ? `${s.leadTimeDays} ${s.leadTimeDays === 1 ? 'day' : 'days'}` : 'Ask them'}</dd></div>
          {s.minOrderText && <div><dt>Minimum order</dt><dd style={{ fontSize: 17 }}>{s.minOrderText}</dd></div>}
          {s.deliveryChargeText && <div><dt>Delivery charge</dt><dd style={{ fontSize: 17 }}>{s.deliveryChargeText}</dd></div>}
        </dl>
        <p className="small">{s.phone ? <>Phone: <a href={`tel:${s.phone}`}>{s.phone}</a></> : <span className="muted">Their phone shows once you add them to a site.</span>}
          {s.gstNo && <> GST {s.gstNo}.</>}</p>
      </section>

      <section aria-labelledby="add">
        <h2 id="add">Add to a site</h2>
        {s.sites.length === 0 ? <p className="muted">You don’t run a site where you can add suppliers.</p> : (
          <ul className="list">
            {s.sites.map((site) => (
              <li key={site.id} className="item row">
                <span>
                  <strong>{site.name}</strong>
                  <span className="small muted">{site.deliversHere === true ? 'They deliver here.' : site.deliversHere === false ? 'This site is outside their area.' : 'Add the site’s pincode to see if they deliver.'}</span>
                </span>
                {site.added ? <span className="pill good">Added</span> : (
                  <button type="button" className="btn small-btn" disabled={action.busy}
                    onClick={() => void action.run(() => api.addFromMarket(site.id, s.id), () => { setDone(`Added to ${site.name}. You can order from them on that site now.`); reload() })}>Add</button>
                )}
              </li>
            ))}
          </ul>
        )}
        {done && <p className="good small" role="status">{done}</p>}
        <ErrorText error={action.error} />
      </section>

      <section aria-labelledby="rates">
        <h2 id="rates">Rate list</h2>
        <ul className="list">
          {s.items.map((i) => (
            <li key={i.id} className="item row num">
              <span>
                <strong>{i.name}</strong>
                <span className="small muted">{i.categoryLabel}{i.minQty != null ? `. Minimum ${qty(i.minQty)} ${unitName(i.unit).toLowerCase()}` : ''}{i.deliveryNote ? `. ${i.deliveryNote}` : ''}. Updated {day(i.rateUpdatedAt)}.</span>
              </span>
              <strong>{i.rate != null ? `${rupees(i.rate)} / ${unitName(i.unit).toLowerCase()}` : 'Ask'}</strong>
            </li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="reviews">
        <h2 id="reviews">Reviews</h2>
        {s.reviews.length === 0 ? <p className="muted">No reviews yet. Only buyers who got a delivery can review.</p> : (
          <ul className="list">
            {s.reviews.map((r, i) => (
              <li key={i} style={{ padding: '12px 0' }} className="stack">
                <span className="num">{stars(r.rating)} <span className="small muted">{day(r.at)}</span></span>
                {r.comment && <p>{r.comment}</p>}
                {r.reply && <p className="small muted">Dealer’s reply: {r.reply}</p>}
              </li>
            ))}
          </ul>
        )}
      </section>
      <p><button type="button" className="btn quiet" onClick={() => setReport(true)}>Report this page</button></p>
      <Sheet open={report} title="Report this page" onClose={() => setReport(false)}>
        <ReportForm supplierId={s.id} onDone={() => { setReport(false); setDone('Thanks. CT will look at this page.') }} />
      </Sheet>
    </Page>
  )
}

function ReportForm({ supplierId, onDone }: { supplierId: number; onDone: () => void }) {
  const [reason, setReason] = useState('')
  const action = useAction()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.reportSupplier(supplierId, reason.trim()), onDone)
  }
  return (
    <form className="form" onSubmit={submit}>
      <label>What’s wrong?<span className="hint">For example: fake business, wrong rates, rude dealer</span>
        <textarea required maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} />
      </label>
      <button className="btn" type="submit" disabled={action.busy}>Send to CT</button>
      <ErrorText error={action.error} />
    </form>
  )
}
