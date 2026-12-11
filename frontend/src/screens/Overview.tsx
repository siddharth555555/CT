/**
 * Project overview: two big buttons for the daily jobs (log today, truck arrived), then the building drawn as
 * a section next to "Needs you" (with mismatch alerts), the day on site, money with a paid bar, and people.
 * On a laptop the cards sit side by side and the two buttons move next to the title.
 */
import { useState, type FormEvent } from 'react'
import { api, type Page as ApiPage, type Role } from '../api'
import { useAction, useLoad } from '../hooks'
import { addDays, day, deliveryName, itemName, memberRoles, qty, roleName, rupees, stageName, todayIso, unitName } from '../format'
import { BuildingSection, ErrorText, Loading, NeedsList, Page, ProjectTabs } from '../ui'
import { canLogWork, canRecordDelivery, inviteLink, managesSite, needsFor, readyOn, inPlan } from '../rules'
import { Icon, Select } from '../shell'
import { TruckButton } from '../truck'

interface Ctx { projectId: number; role: Role; me: number }

/** Data some roles may not see (orders, payments) loads as empty instead of failing the page. */
const orEmpty = <T,>(p: Promise<T[]>) => p.catch(() => [] as T[])
const emptyPage = <T,>(p: Promise<ApiPage<T>>) =>
  p.catch((): ApiPage<T> => ({ items: [], total: 0, page: 0, size: 0, sum: 0 }))

export default function Overview({ projectId, role, me, onChanged }: Ctx & { onChanged: () => void }) {
  const { data, error, reload } = useLoad(() => Promise.all([
    api.project(projectId), api.stages(projectId).then(inPlan),
    api.milestones(projectId, { size: 200, sort: 'oldest' }).then((p) => p.items),
    emptyPage(api.orders(projectId, { size: 200 })).then((p) => p.items),
    api.members(projectId), orEmpty(api.suppliers(projectId)),
    // Only `sum` is used: the total paid over all payments.
    emptyPage(api.payments(projectId, { size: 1 })),
    api.agreements(projectId, { waiting: true, size: 50 }).then((p) => p.items),
    api.alerts(projectId),
  ]), `overview-${projectId}`)
  const start = useAction()

  if (!data) return <Loading error={error} />
  const [project, stages, milestones, orders, members, suppliers, paymentPage, agreements, alerts] = data
  const needs = needsFor({ projectId, me, role, stages, milestones, orders, agreements, alerts })
  const manages = managesSite(role, project.siteLead)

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

  const done = stages.filter((s) => s.status === 'DONE').length
  const contract = project.contractValue ?? 0
  const paidPct = contract > 0 ? Math.min(100, Math.round((paid / contract) * 100)) : 0
  const askedPct = contract > 0 ? Math.min(100 - paidPct, Math.round((asked / contract) * 100)) : 0
  const open = project.status !== 'COMPLETED'
  const logButton = project.status === 'ACTIVE' && canLogWork(role)
    ? <a className="btn" href={`#/p/${projectId}/log`}><Icon name="plus" />Log today’s material</a> : undefined
  const truckButton = open && canRecordDelivery(role) ? <TruckButton projectId={projectId} suppliers={suppliers} secondary /> : undefined
  const actions = logButton || truckButton ? <>{truckButton}{logButton}</> : undefined
  const contractName = project.contractType === 'LABOUR_ONLY' ? 'Labour only' : project.contractType === 'LABOUR_MATERIAL' ? 'Labour + material' : project.contractType === 'TURNKEY' ? 'Turnkey' : null

  return (
    <Page
      back={{ href: '#/', label: 'Your sites' }}
      title={project.name}
      sub={[
        project.projectType === 'NEW_BUILD' ? `${project.floors === 1 ? 'Ground floor only' : `G+${(project.floors ?? 1) - 1}`} new build` : 'Renovation',
        contractName,
        project.startDate ? `Site work started ${day(project.startDate)}` : 'Site work not started',
        project.status === 'COMPLETED' ? 'Handed over' : null,
      ].filter(Boolean).join(' · ')}
      tabs={<ProjectTabs projectId={projectId} role={role} current="overview" />}
      actions={actions}
    >
      {project.status === 'PLANNING' && manages && (
        <div className="panel callout stack">
          <p>Planning stages can be worked on now. Start site work when construction begins.</p>
          <button className="btn" type="button" disabled={start.busy}
            onClick={() => void start.run(() => api.startProject(projectId), () => { reload(); onChanged() })}>Start site work</button>
          <ErrorText error={start.error} />
        </div>
      )}

      {actions && <div className={`phone-only big-actions${logButton && truckButton ? '' : ' one'}`}>{logButton}{truckButton}</div>}

      <div className="wide-row">
        <section className="card" aria-labelledby="progress">
          <div className="head"><h2 id="progress">Building progress</h2><span className="aside num">{done} of {stages.length} stages done</span></div>
          {going && (
            <a className="now" href={`#/p/${projectId}/stages/${going.id}`} style={{ textDecoration: 'none', color: 'inherit' }}>
              <span><strong>Now: {stageName(going)}</strong>
                <span>{goingReady ? <>Can be marked done from {day(goingReady)}.</> : 'In progress.'}</span></span>
            </a>
          )}
          <BuildingSection projectId={projectId} stages={stages} />
          <p className="small muted num">Planning {planning.filter((s) => s.status === 'DONE').length} of {planning.length} done. <a href={`#/p/${projectId}/stages`}>See all {stages.length} stages</a></p>
        </section>

        <section className="card" aria-labelledby="needs">
          <div className="head"><h2 id="needs">Needs you</h2>{needs.length > 0 && <span className="pill wait">{needs.length}</span>}</div>
          <NeedsList needs={needs} />
        </section>
      </div>

      <div className="two">
        {project.status !== 'PLANNING' && <DaySummary projectId={projectId} />}

        <section className="card" aria-labelledby="money">
          <div className="head"><h2 id="money">Money</h2><a href={`#/p/${projectId}/money`}>Open money</a></div>
          {contract > 0 && (
            <div className="stack">
              <div className="row small num"><span>Paid {paidPct}% of {rupees(contract)}</span><span className="muted">{rupees(Math.max(contract - paid, 0))} left</span></div>
              <span className="bar" aria-hidden="true"><span className="good" style={{ width: `${paidPct}%` }} /><span className="asked" style={{ width: `${askedPct}%` }} /></span>
            </div>
          )}
          <dl className="figures num">
            <div><dt>Contract value</dt><dd>{rupees(project.contractValue) || 'Not set'}</dd></div>
            <div><dt>Paid so far</dt><dd className="good">{rupees(paid)}</dd></div>
            <div><dt>Payment asked</dt><dd className={asked > 0 ? 'waiting' : ''}>{rupees(asked)}</dd></div>
            <div><dt>Owed for deliveries</dt><dd>{rupees(owedToSuppliers)}</dd></div>
          </dl>
        </section>
      </div>

      <section className="card" aria-labelledby="team">
        <div className="head">
          <h2 id="team">People on this site</h2>
          <span className="row" style={{ gap: 16 }}>
            <a href={`#/p/${projectId}/docs`}>Documents</a>
            {role === 'OWNER' && <a href={`#/p/${projectId}/history`}>See site history</a>}
          </span>
        </div>
        <ul className="people">
          {members.map((m) => (
            <li key={m.memberId}>
              <Avatar name={m.name ?? m.phone} tone={m.role} />
              <span><strong style={{ fontWeight: 600 }}>{m.name ?? m.phone}</strong><span className="muted">{roleName[m.role]}</span>
                {!m.joined && <Invite canSend={manages} phone={m.phone} name={m.name} project={project.name} as={roleName[m.role].toLowerCase()} />}
              </span>
            </li>
          ))}
          {suppliers.map((s) => (
            <li key={`s-${s.supplierId}`}>
              <Avatar name={s.name ?? s.phone} tone="SUPPLIER" />
              <span><strong style={{ fontWeight: 600 }}>{s.name ?? s.phone}</strong><span className="muted">Supplier: {s.items.map(itemName).join(', ').toLowerCase()}</span>
                {!s.joined && <Invite canSend={manages} phone={s.phone} name={s.name} project={project.name} as="a supplier" />}
              </span>
            </li>
          ))}
        </ul>
        {manages && <AddPeople projectId={projectId} onAdded={reload} />}
      </section>
    </Page>
  )
}

const avatarColour: Partial<Record<Role, string>> = {
  OWNER: '#4A5568', CONTRACTOR: '#14213D', ARCHITECT: '#334E7E', ENGINEER: '#15803D', SUPPLIER: '#92400E',
}

/** Initials in a circle, coloured by role. */
function Avatar({ name, tone }: { name: string; tone: Role }) {
  const initials = name.split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0]).join('').toUpperCase()
  return <span className="avatar" aria-hidden="true" style={{ background: avatarColour[tone] ?? '#3B4659' }}>{initials}</span>
}

/**
 * "Invited, not joined yet" under someone who hasn't logged in (F02). The owner (or site lead) gets a button that opens
 * WhatsApp with the invite ready to send from their own phone.
 */
function Invite({ canSend, phone, name, project, as }: { canSend: boolean; phone: string; name: string | null; project: string; as: string }) {
  return (
    <span className="small" style={{ display: 'block' }}>
      <span className="waiting">Invited, not joined yet.</span>{' '}
      {canSend && <a href={inviteLink(phone, name, project, as)} target="_blank" rel="noreferrer">Send invite on WhatsApp</a>}
    </span>
  )
}

/** Forms to add a member (by role) or link a supplier, for the owner or the contractor who set the site up. */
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
          <Select value={kind} onChange={(v) => setKind(v as 'member' | 'supplier')}>
            <option value="member">A person who works on the site</option>
            <option value="supplier">A supplier</option>
          </Select>
        </label>
        <div className="pair">
          <label>Mobile number<input type="tel" required value={phone} onChange={(e) => setPhone(e.target.value)} /></label>
          <label>Name<input maxLength={120} value={name} onChange={(e) => setName(e.target.value)} /></label>
        </div>
        {kind === 'member' ? (
          <label>Role
            <Select value={role} onChange={(v) => setRole(v as Role)}>
              {memberRoles.map((r) => <option key={r} value={r}>{roleName[r]}</option>)}
            </Select>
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

/**
 * What happened on site on one day (F24): material used, deliveries, stages started or finished and
 * money paid (only for those who see payments). Today by default; the owner can step back a day.
 */
function DaySummary({ projectId }: { projectId: number }) {
  const today = todayIso()
  const [date, setDate] = useState(today)
  const { data, error } = useLoad(() => api.summary(projectId, date), `summary-${projectId}-${date}`)
  const yesterday = addDays(today, -1)

  return (
    <section className="card" aria-labelledby="day">
      <div className="head">
        <h2 id="day">{date === today ? 'Today on site' : `On site, ${day(date)}`}</h2>
        <input type="date" className="day-pick" aria-label="Day" max={today} value={date} onChange={(e) => setDate(e.target.value || today)} />
      </div>
      <div className="chips-row" role="group" aria-label="Day">
        <button type="button" className="chip" aria-pressed={date === today} onClick={() => setDate(today)}>Today</button>
        <button type="button" className="chip" aria-pressed={date === yesterday} onClick={() => setDate(yesterday)}>Yesterday</button>
      </div>
      {!data ? <Loading error={error} /> : (
        <ul className="list summary">
          <li className="item"><span><strong>Material used</strong>
            {data.log && data.log.items.length > 0
              ? <span className="small num">{data.log.items.map((i) => `${qty(i.quantity)} ${unitName(i.unit)} ${itemName(i.item).toLowerCase()}`).join(', ')}</span>
              : <span className={`small${data.log ? ' muted' : ' waiting'}`}>{data.log ? 'None' : 'Not logged yet'}</span>}
            {data.log?.note && <span className="small muted">“{data.log.note}”</span>}
            {data.log && <a className="small" href={`#/p/${projectId}/log?date=${date}`}>
              {data.log.attachments.length > 0 ? `See the log and ${data.log.attachments.length} photo${data.log.attachments.length === 1 ? '' : 's'}` : 'See the log'}</a>}
          </span></li>
          <li className="item"><span><strong>Deliveries</strong>
            {data.deliveries.length === 0 ? <span className="small muted">None</span> : data.deliveries.map((d) => (
              <a key={d.deliveryId} className="small num" style={{ display: 'block' }} href={`#/p/${projectId}/orders/${d.orderId}`}>
                {d.supplierName ?? 'Supplier'}: {itemName(d.item).toLowerCase()}, {qty(d.quantity)} {unitName(d.unit)}. {deliveryName[d.status]}.
              </a>
            ))}
          </span></li>
          <li className="item"><span><strong>Stages</strong>
            {data.stages.length === 0 ? <span className="small muted">No change</span> : data.stages.map((s) => (
              <a key={s.id} className="small" style={{ display: 'block' }} href={`#/p/${projectId}/stages/${s.id}`}>
                {s.finished ? 'Finished' : 'Started'} {stageName(s).toLowerCase()}
              </a>
            ))}
          </span></li>
          {data.paidTotal != null && (
            <li className="item"><span><strong>Paid</strong>
              <span className="small num">{data.paidTotal > 0 ? `${rupees(data.paidTotal)} in ${data.payments?.length} payment${data.payments?.length === 1 ? '' : 's'}` : 'Nothing'}</span>
            </span></li>
          )}
        </ul>
      )}
    </section>
  )
}
