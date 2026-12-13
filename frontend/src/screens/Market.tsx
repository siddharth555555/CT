/**
 * Find suppliers (owners and contractors only; a pure supplier or the site team never sees it). Pick a
 * category and a site: dealers who deliver to that site's pincode come first, then others, by rating,
 * lowest rate or newest rates. Each card opens the dealer's page.
 */
import { useState } from 'react'
import { api, type Home } from '../api'
import { setQuery, useLoad } from '../hooks'
import { categoryLabel, day, rupees, stars, unitName } from '../format'
import { Loading, Page } from '../ui'
import { Select } from '../shell'

export default function Market({ query, home }: { query: URLSearchParams; home: Home }) {
  const categories = useLoad(api.categories, 'categories')
  const buyerSites = home.sites.filter((s) => s.side)
  const category = query.get('category') ?? ''
  const site = query.get('site') ?? (buyerSites[0] ? String(buyerSites[0].id) : '')
  const sort = query.get('sort') ?? 'rating'
  const q = query.get('q') ?? ''
  const [text, setText] = useState(q)
  const { data, error } = useLoad(() => api.market({
    category: category || undefined, q: q || undefined, projectId: site ? Number(site) : undefined, sort,
  }), `market-${category}-${site}-${sort}-${q}`)

  if (!home.market) return <Loading error="Finding suppliers is for owners and contractors." />
  return (
    <Page title="Find suppliers" sub="Dealers who made a page on CT. Rates are what they list; confirm before you order.">
      <section className="panel form" aria-label="Filters">
        <div className="pair">
          <label>Material
            <Select value={category} onChange={(v) => setQuery({ category: v })}>
              <option value="">All materials</option>
              {(categories.data ?? []).map((c) => <option key={c.code} value={c.code}>{c.label}</option>)}
            </Select>
          </label>
          {buyerSites.length > 0 && (
            <label>Deliver to
              <Select value={site} onChange={(v) => setQuery({ site: v })}>
                <option value="">Any place</option>
                {buyerSites.map((s) => <option key={s.id} value={String(s.id)}>{s.name}</option>)}
              </Select>
            </label>
          )}
        </div>
        <div className="pair">
          <label>Name or item
            <input value={text} onChange={(e) => setText(e.target.value)} onBlur={() => setQuery({ q: text.trim() })}
              onKeyDown={(e) => { if (e.key === 'Enter') setQuery({ q: text.trim() }) }} placeholder="e.g. UltraTech" />
          </label>
          <label>Sort by
            <Select value={sort} onChange={(v) => setQuery({ sort: v })}>
              <option value="rating">Best rated</option>
              <option value="rate">Lowest rate</option>
              <option value="fresh">Newest rates</option>
            </Select>
          </label>
        </div>
      </section>
      {!data ? <Loading error={error} /> : data.length === 0 ? <p className="muted">No dealers match yet. Try another material or place.</p> : (
        <ul className="list">
          {data.map((s) => (
            <li key={s.id}>
              <a className="item" href={`#/market/${s.id}`}>
                <span>
                  <strong>{s.businessName}</strong>
                  <span className="small muted">{[s.city, s.categories.map((c) => categoryLabel(categories.data, c)).join(', ')].filter(Boolean).join('. ')}</span>
                  <span className="small num">
                    {s.priceFrom != null && <>From {rupees(s.priceFrom)} a {unitName(s.priceUnit ?? '').toLowerCase()}{s.priceItem ? ` (${s.priceItem})` : ''}. </>}
                    {stars(s.rating)}{s.reviewCount ? ` from ${s.reviewCount}` : ''}.
                    {s.leadTimeDays != null && ` Delivers in ${s.leadTimeDays} ${s.leadTimeDays === 1 ? 'day' : 'days'}.`}
                    {s.rateUpdatedAt && ` Rates from ${day(s.rateUpdatedAt)}.`}
                  </span>
                </span>
                <span className="stack" style={{ alignItems: 'flex-end', flex: '0 0 auto' }}>
                  {s.deliversHere === true && <span className="pill good">Delivers here</span>}
                  {s.deliversHere === false && <span className="pill">Not this area</span>}
                  {s.onMySites && <span className="pill going">On your site</span>}
                </span>
              </a>
            </li>
          ))}
        </ul>
      )}
    </Page>
  )
}
