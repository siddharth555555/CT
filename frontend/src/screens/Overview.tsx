/**
 * Project overview. On a phone: the building section, "Needs you", money, people.
 * On a desktop the same page widens into the dashboard and adds stock, payment terms and recent payments.
 */
import { useState, type FormEvent } from 'react'
import { api, type Page as ApiPage, type Role } from '../api'
import { useAction, useLoad } from '../hooks'
import { day, itemName, memberRoles, unitName, modeName, milestoneStatusName, qty, roleName, rupees, stageName } from '../format'
import { BuildingSection, ErrorText, Loading, NeedsList, Page, ProjectTabs } from '../ui'
import { needsFor, readyOn } from '../rules'

interface Ctx { projectId: number; role: Role; me: number }

/** Data some roles may not see (orders, payments) loads as empty instead of failing the page. */
const orEmpty = <T,>(p: Promise<T[]>) => p.catch(() => [] as T[])
const emptyPage = <T,>(p: Promise<ApiPage<T>>) =>
  p.catch((): ApiPage<T> => ({ items: [], total: 0, page: 0, size: 0, sum: 0 }))

export default function Overview({ projectId, role, me, onChanged }: Ctx & { onChanged: () => void }) {
  const { data, error, reload } = useLoad(() => Promise.all([
    api.project(projectId), api.stages(projectId),
    api.milestones(projectId, { size: 200, sort: 'oldest' }).then((p) => p.items),
    emptyPage(api.orders(projectId, { size: 200 })).then((p) => p.items),
    api.members(projectId), orEmpty(api.suppliers(projectId)), api.stock(projectId),
    // A page of 6 for the table; `sum` is the total paid over all payments.
    emptyPage(api.payments(projectId, { size: 6 })),
    api.agreements(projectId, { waiting: true, size: 50 }).then((p) => p.items),
  ]), `overview-${projectId}`)
  const start = useAction()

  if (!data) return <Loading error={error} />
  const [project, stages, milestones, orders, members, suppliers, stock, paymentPage, agreements] = data
  const payments = paymentPage.items
  const needs = needsFor({ projectId, me, role, stages, milestones, orders, agreements })
  const owner = role === 'OWNER'

  const paid = paymentPage.sum ?? 0
  // Owed only for what has arrived: delivered value minus paid, per order (advances can make it negative).
  const owedToSuppliers = orders.reduce((sum, o) => {
    const deliveredValue = o.lines.reduce((v, l) => v + l.deliveredQty * (l.rate ?? 0), 0)
    return sum + Math.max(deliveredValue - (o.money?.paid ?? 0), 0)
  }, 0)
  const asked = milestones.filter((m) => m.status === 'REQUESTED').reduce((sum, m) => sum + m.amount, 0)
  const going = stages.find((s) => s.status === 'IN_PROGRESS')
  const goingReady = going && readyOn(going)
  const planning = stages.filter((s) => s.phase === 'PLANNING')

  return (
    <Page
      back={{ href: '#/', label: 'Your sites' }}
      title={project.name}
      sub={`${project.projectType === 'NEW_BUILD' ? `New build, ${project.floors === 1 ? 'ground floor only' : `ground + ${(project.floors ?? 1) - 1} ${project.floors === 2 ? 'floor' : 'floors'}`}` : 'Renovation'}. ${project.startDate ? `Site work started ${day(project.startDate)}.` : 'Site work not started.'}`}
      tabs={<ProjectTabs projectId={projectId} current="overview" />}
    >
      {project.status === 'PLANNING' && owner && (
        <div className="panel callout stack">
          <p>Planning stages can be worked on now. Start site work when construction begins.</p>
          <button className="btn" type="button" disabled={start.busy}
            onClick={() => void start.run(() => api.startProject(projectId), () => { reload(); onChanged() })}>Start site work</button>
          <ErrorText error={start.error} />
        </div>
      )}

      <div className="wide-row">
        <section className="panel grow" aria-label="Building progress by floor">
          <BuildingSection projectId={projectId} stages={stages} />
          {going && (
            <p style={{ marginTop: 12, fontSize: 16 }}>
              Now: <a href={`#/p/${projectId}/stages/${going.id}`}>{stageName(going)}</a>
              {goingReady ? <>. Can be marked done from <strong>{day(goingReady)}</strong>.</> : '.'}
            </p>
          )}
          <p className="small muted num" style={{ marginTop: 6 }}>
            Planning {planning.filter((s) => s.status === 'DONE').length} of {planning.length} done.
          </p>
          <a href={`#/p/${projectId}/stages`} style={{ display: 'inline-block', marginTop: 10, fontWeight: 600 }}>See all {stages.length} stages</a>
        </section>

        <section aria-labelledby="needs">
          <h2 id="needs">Needs you</h2>
          <NeedsList needs={needs} />
        </section>
      </div>

      <section aria-labelledby="money">
        <h2 id="money">Money</h2>
        <dl className="figures num">
          <div><dt>Contract value</dt><dd>{rupees(project.contractValue) || 'Not set'}</dd></div>
          <div><dt>Paid so far</dt><dd>{rupees(paid)}</dd></div>
          <div><dt>Owed for deliveries</dt><dd>{rupees(owedToSuppliers)}</dd></div>
          <div><dt>Payment asked</dt><dd>{rupees(asked)}</dd></div>
        </dl>
      </section>

      <div className="wide-row desk-only">
        <section aria-labelledby="stock">
          <h2 id="stock">Stock on site</h2>
          {stock.length === 0 ? <p className="muted">Nothing ordered yet.</p> : (
            <div className="table-box">
              <table className="t num">
                <thead><tr><th scope="col">Item</th><th scope="col" className="r">Ordered</th><th scope="col" className="r">Delivered</th><th scope="col" className="r">Checked</th></tr></thead>
                <tbody>
                  {stock.map((s) => (
                    <tr key={`${s.item}-${s.unit}`}><td>{itemName(s.item)}</td><td className="r">{qty(s.ordered)} {unitName(s.unit)}</td><td className="r">{qty(s.delivered)}</td><td className="r">{qty(s.confirmed)}</td></tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
        <section aria-labelledby="terms">
          <h2 id="terms">Payment terms</h2>
          {milestones.length === 0 ? <p className="muted">No terms agreed yet.</p> : (
            <div className="table-box">
              <table className="t num">
                <thead><tr><th scope="col">For</th><th scope="col">Payee</th><th scope="col" className="r">Amount</th><th scope="col">Status</th></tr></thead>
                <tbody>
                  {milestones.map((m) => (
                    <tr key={m.id}><td>{m.title}</td><td>{m.payeeName}</td><td className="r">{rupees(m.amount)}</td>
                      <td className={m.status === 'PROPOSED' || m.status === 'REQUESTED' ? 'waiting' : m.status === 'APPROVED' ? 'good' : ''}>{milestoneStatusName[m.status]}</td></tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </div>

      {payments.length > 0 && (
        <section aria-labelledby="paid" className="desk-only">
          <h2 id="paid">Recent payments</h2>
          <div className="table-box">
            <table className="t num">
              <thead><tr><th scope="col">Date</th><th scope="col">For</th><th scope="col">Mode</th><th scope="col" className="r">Amount</th></tr></thead>
              <tbody>
                {payments.map((p) => (
                  <tr key={p.id}><td>{day(p.paidOn)}</td>
                    <td>{p.orderId ? `Order ${p.orderId}` : milestones.find((m) => m.id === p.milestoneId)?.title ?? 'Payment terms'}</td>
                    <td>{modeName(p.mode)}</td><td className="r">{rupees(p.amount)}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      <section aria-labelledby="team">
        <h2 id="team">People on this site</h2>
        <ul className="people">
          {members.map((m) => <li key={m.memberId}><strong style={{ fontWeight: 600 }}>{m.name ?? m.phone}</strong><br /><span className="muted">{roleName[m.role]}</span></li>)}
          {suppliers.map((s) => <li key={`s-${s.supplierId}`}><strong style={{ fontWeight: 600 }}>{s.name ?? s.phone}</strong><br /><span className="muted">Supplier: {s.items.map(itemName).join(', ').toLowerCase()}{s.registered ? '' : ', contact only'}</span></li>)}
        </ul>
        {owner && <AddPeople projectId={projectId} onAdded={reload} />}
      </section>
    </Page>
  )
}

/** Owner-only forms to add a member (by role) or link a supplier (with the items they supply). */
function AddPeople({ projectId, onAdded }: { projectId: number; onAdded: () => void }) {
  const [kind, setKind] = useState<'member' | 'supplier'>('member')
  const [phone, setPhone] = useState('')
  const [name, setName] = useState('')
  const [role, setRole] = useState<Role>('CONTRACTOR')
  const [items, setItems] = useState('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(
      () => kind === 'member'
        ? api.addMember(projectId, { phone: phone.trim(), name: name.trim() || undefined, role })
        : api.addSupplier(projectId, { phone: phone.trim(), name: name.trim() || undefined, items: items.split(',').map((i) => i.trim()).filter(Boolean) }),
      () => { setPhone(''); setName(''); setItems(''); onAdded() },
    )
  }

  return (
    <details style={{ marginTop: 12 }}>
      <summary>Add a person or supplier</summary>
      <form className="form" onSubmit={submit}>
        <label>Adding
          <select value={kind} onChange={(e) => setKind(e.target.value as 'member' | 'supplier')}>
            <option value="member">A person who works on the site</option>
            <option value="supplier">A supplier</option>
          </select>
        </label>
        <div className="pair">
          <label>Mobile number<input type="tel" required value={phone} onChange={(e) => setPhone(e.target.value)} /></label>
          <label>Name<input maxLength={120} value={name} onChange={(e) => setName(e.target.value)} /></label>
        </div>
        {kind === 'member' ? (
          <label>Role
            <select value={role} onChange={(e) => setRole(e.target.value as Role)}>
              {memberRoles.map((r) => <option key={r} value={r}>{roleName[r]}</option>)}
            </select>
          </label>
        ) : (
          <label>Supplies<span className="hint">Separate with commas, e.g. cement, steel</span>
            <input required value={items} onChange={(e) => setItems(e.target.value)} />
          </label>
        )}
        <button className="btn" type="submit" disabled={action.busy}>{kind === 'member' ? 'Add person' : 'Add supplier'}</button>
        <ErrorText error={action.error} />
      </form>
    </details>
  )
}
