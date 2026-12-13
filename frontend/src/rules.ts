/** Business rules the screens share: stage readiness, whose turn it is on terms, round diffs, and the "Needs you" list. */
import type { Agreement, Alert, DailyLog, Delivery, Member, Milestone, Negotiated, Order, OrderLine, Role, Stage } from './api'
import { addDays, day, itemName, qty, roleName, rupees, stageName, todayIso, unitName } from './format'

/** Day the stage may be marked done (start + wait days), or null if it has no wait. */
export function readyOn(s: Stage): string | null {
  return s.waitDays > 0 && s.startedOn ? addDays(s.startedOn, s.waitDays) : null
}

/** Roles that may add delivery photos and bills (RECORD_DELIVERY or RESPOND_ORDER in the backend config). */
const ORDER_FILE_ROLES: Role[] = ['OWNER', 'CONTRACTOR', 'SUPERVISOR', 'SUPPLIER']

/**
 * Whether bill files and truck photos can still be added. They lock once the order is turned down or
 * cancelled; a truck's photos also lock once the site confirms it.
 */
export function orderFilesOpen(role: Role, order: Order, truck?: Delivery): boolean {
  if (!ORDER_FILE_ROLES.includes(role) || order.status === 'REJECTED' || order.status === 'CANCELLED') return false
  return truck?.status !== 'CONFIRMED'
}

/**
 * Whether the caller sees an order's rates, bill amount and bill files. The owner's orders show them to
 * everyone; a contractor's order (he buys the material) only to him and the supplier, who get its money.
 */
export function seesRates(order: Order): boolean {
  return order.boughtBy === 'OWNER' || order.money != null
}

/** The stages still in this site's plan: skipped ones count nowhere (progress, pickers, the drawing). */
export function inPlan(stages: Stage[]): Stage[] {
  return stages.filter((s) => s.status !== 'SKIPPED')
}

/** Adds people and edits the site: the owner, or the contractor who set the site up (site lead). */
export function managesSite(role: Role, siteLead: boolean): boolean {
  return role === 'OWNER' || siteLead
}

/** Roles that add to the document vault (UPLOAD_DOCUMENTS in the backend config). Everyone else on site reads it. */
export function canUploadDocuments(role: Role): boolean {
  return role === 'OWNER' || role === 'CONTRACTOR' || role === 'ARCHITECT' || role === 'ENGINEER'
}

/** Roles that record deliveries and bills (RECORD_DELIVERY in the backend config). */
export function canRecordDelivery(role: Role): boolean {
  return ORDER_FILE_ROLES.includes(role)
}

/** Roles that confirm or dispute a truck (CONFIRM_DELIVERY in the backend config). */
export function canCheckDelivery(role: Role): boolean {
  return role === 'OWNER' || role === 'SUPERVISOR'
}

/** The owner can reject a truck already confirmed (e.g. by the supervisor); it goes back to disputed. */
export function canRejectTruck(role: Role, truck: Delivery): boolean {
  return role === 'OWNER' && truck.status === 'CONFIRMED'
}

/** Trucks the site hasn't checked yet, oldest first, with their line. */
export function trucksToCheck(order: Order): { line: OrderLine; truck: Delivery }[] {
  return order.lines.flatMap((line) => line.deliveries.filter((d) => d.status === 'RECORDED').map((truck) => ({ line, truck })))
}

/**
 * A wa.me link that opens WhatsApp on this phone with an invite ready to send (F02). No WhatsApp
 * Business account is needed: the owner sends it from their own WhatsApp.
 */
export function inviteLink(phone: string, name: string | null, projectName: string, as: string): string {
  const text = `Hi${name ? ` ${name}` : ''}, I've added you to ${projectName} on CT as ${as}. `
    + `Open ${window.location.origin} and log in with this number (${phone}) to see the site.`
  return `https://wa.me/${phone.replace(/\D/g, '')}?text=${encodeURIComponent(text)}`
}

/** Roles that keep the daily "used today" log (LOG_WORK in the backend config). */
export function canLogWork(role: Role): boolean {
  return role === 'CONTRACTOR'
}

/** Stage photos: the owner, the stage's own role or its checker, until the stage is done. */
export function stageFilesOpen(role: Role, s: Stage): boolean {
  return s.status !== 'DONE' && s.status !== 'SKIPPED' && (role === 'OWNER' || role === s.role || role === s.signoffRole)
}

/** Proof of work: only the payee, from agreement until the owner approves the payment. */
export function proofOpen(m: Milestone, me: number): boolean {
  return m.payeeUserId === me && (m.status === 'AGREED' || m.status === 'REQUESTED' || m.status === 'REJECTED')
}

/** Where a negotiation stands for the signed-in person. */
export interface Turn {
  open: boolean
  /** The caller answers the current round (accept, decline, send changes). */
  answering: boolean
  /** The caller sent the current round (may withdraw). */
  sending: boolean
}

/**
 * An owner answers rounds the party sent; the party answers rounds the owner side sent.
 * `open` is true while the current round waits for an answer.
 */
export function turnOf(n: Negotiated, open: boolean, partyUserId: number, me: number, role: Role): Turn {
  const byParty = n.proposedBy === partyUserId
  const owner = role === 'OWNER'
  return {
    open,
    answering: open && (byParty ? owner : partyUserId === me),
    sending: open && (byParty ? partyUserId === me : owner),
  }
}

/** "Siddharth (owner)" for a user id, from the project's members. */
export function personName(members: Member[], userId: number | null): string {
  const m = members.find((x) => x.userId === userId)
  if (!m) return 'Someone who has left'
  return `${m.name ?? m.phone} (${roleName[m.role].toLowerCase()})`
}

export type Line = { kind: 'same' | 'add' | 'del'; text: string }

/** Line-by-line difference (longest common subsequence): what was removed and added. */
export function diffLines(before: string, after: string): Line[] {
  const a = before.split('\n')
  const b = after.split('\n')
  const n = a.length
  const m = b.length
  const lcs: number[][] = Array.from({ length: n + 1 }, () => new Array<number>(m + 1).fill(0))
  for (let i = n - 1; i >= 0; i--) {
    for (let j = m - 1; j >= 0; j--) {
      lcs[i][j] = a[i] === b[j] ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1])
    }
  }
  const out: Line[] = []
  let i = 0
  let j = 0
  while (i < n && j < m) {
    if (a[i] === b[j]) { out.push({ kind: 'same', text: a[i] }); i++; j++ }
    else if (lcs[i + 1][j] >= lcs[i][j + 1]) { out.push({ kind: 'del', text: a[i] }); i++ }
    else { out.push({ kind: 'add', text: b[j] }); j++ }
  }
  while (i < n) out.push({ kind: 'del', text: a[i++] })
  while (j < m) out.push({ kind: 'add', text: b[j++] })
  return out
}


export interface Need { key: string; href: string; title: string; detail: string; waiting: boolean }

/**
 * What the signed-in person should act on in one project, built from data the screens already load:
 * deliveries to check, terms to answer, payment requests to approve, stages to sign off or close, and
 * mismatch alerts (F23). A late-truck alert shares its key with the "check the delivery" item, so a
 * person who can check it sees one entry.
 */
export function needsFor(input: {
  projectId: number; me: number; role: Role; stages: Stage[]; milestones: Milestone[]; orders: Order[]
  /** Agreements already filtered to those waiting for the caller's answer. */
  agreements: Agreement[]
  alerts: Alert[]
}): Need[] {
  const { projectId, me, role, stages, milestones, orders, agreements, alerts } = input
  const needs: Need[] = []
  const today = todayIso()

  if (canCheckDelivery(role)) {
    for (const o of orders) {
      for (const { line: l, truck } of trucksToCheck(o)) {
        needs.push({
          key: `truck-${truck.id}`, href: `#/p/${projectId}/orders/${o.id}`, waiting: true,
          title: `Check the ${itemName(l.item).toLowerCase()} delivery`,
          detail: `${o.supplierName ?? o.supplierPhone} delivered ${qty(truck.quantity)} ${unitName(l.unit)} on ${day(truck.deliveredOn)}. Confirm or dispute.`,
        })
      }
    }
  }

  const keys = new Set(needs.map((n) => n.key))
  for (const a of alerts) {
    const need = alertNeed(projectId, a)
    if (!keys.has(need.key)) needs.push(need)
  }

  for (const a of agreements) {
    needs.push({
      key: `a-${a.id}`, href: `#/p/${projectId}/agreements/${a.id}`, waiting: false,
      title: `Answer the agreement “${a.title}”`, detail: `Round ${a.roundNo}, with ${a.partyName ?? 'a member'}.`,
    })
  }

  for (const m of milestones) {
    const href = `#/p/${projectId}/terms/${m.id}`
    if (turnOf(m, m.status === 'PROPOSED', m.payeeUserId, me, role).answering) {
      needs.push({ key: `m-${m.id}`, href, waiting: false, title: `Answer the payment terms “${m.title}”`, detail: `Round ${m.roundNo}: ${rupees(m.amount)} to ${m.payeeName ?? 'payee'}.` })
    } else if (m.status === 'REQUESTED' && role === 'OWNER') {
      needs.push({ key: `m-${m.id}`, href, waiting: false, title: `Approve “${m.title}”`, detail: `${m.payeeName ?? 'Payee'} asked for ${rupees(m.amount)}.` })
    } else if (m.status === 'AGREED' && m.payeeUserId === me) {
      needs.push({ key: `m-${m.id}`, href, waiting: false, title: `Ask for “${m.title}”`, detail: `${rupees(m.amount)} is agreed. Ask when the work is done.` })
    }
  }

  for (const s of stages.filter((s) => s.status === 'IN_PROGRESS')) {
    const href = `#/p/${projectId}/stages/${s.id}`
    const ready = readyOn(s)
    if (s.signoffRole === role && !s.signedOffAt) {
      needs.push({ key: `so-${s.id}`, href, waiting: false, title: `Sign off ${stageName(s).toLowerCase()}`, detail: 'Check the work so it can be marked done.' })
    } else if (s.role === role && (!s.signoffRole || s.signedOffAt) && (!ready || ready <= today)) {
      needs.push({ key: `done-${s.id}`, href, waiting: false, title: `Mark ${stageName(s).toLowerCase()} done`, detail: 'All checks are complete.' })
    }
  }
  return needs
}

/** A mismatch alert as a "Needs you" entry: overuse links to the daily log, delivery alerts to the order. */
export function alertNeed(projectId: number, a: Alert): Need {
  const order = `#/p/${projectId}/orders/${a.orderId}`
  const dealer = a.supplierName ?? 'The supplier'
  if (a.type === 'ORDER_LATE') {
    return { key: `late-${a.orderId}`, href: order, waiting: true, title: `Order ${a.orderId} is late`,
      detail: `${dealer} said it would come by ${day(a.since)}. Call them or change the order.` }
  }
  if (a.type === 'PAYMENT_NOT_RECEIVED') {
    return { key: `nr-${a.orderId}-${a.since}-${a.amount}`, href: order, waiting: true,
      title: `${dealer} says ${rupees(a.amount)} didn’t reach them`,
      detail: `Paid ${day(a.since)} on order ${a.orderId}. Check the transfer and talk to them.` }
  }
  if (a.type === 'RECEIPT_WAITING') {
    return { key: `rc-${a.orderId}-${a.since}-${a.amount}`, href: order, waiting: true,
      title: `${dealer} got ${rupees(a.amount)}: is that right?`,
      detail: `They entered it for order ${a.orderId} on ${day(a.since)}. Confirm it so it counts as paid.` }
  }
  const [item, unit, quantity] = [a.item ?? '', a.unit ?? '', a.quantity ?? 0]
  const what = `${qty(quantity)} ${unitName(unit)} ${itemName(item).toLowerCase()}`
  if (a.type === 'OVERUSED') {
    return {
      key: `over-${a.item}-${a.unit}`, href: `#/p/${projectId}/log`, waiting: true,
      title: `More ${itemName(item).toLowerCase()} used than delivered`,
      detail: `${what} logged beyond what arrived. Check the log or a missing delivery.`,
    }
  }
  const from = `${a.supplierName ?? 'Supplier'}${a.since ? `, ${day(a.since)}` : ''}`
  const href = `#/p/${projectId}/orders/${a.orderId}`
  if (a.type === 'BILL_ABOVE_DELIVERED') {
    return { key: `bill-${a.lineId}`, href, waiting: true,
      title: `${itemName(item)} bill is ${rupees(a.amount)} too high`,
      detail: `${from}: billed more than the ${qty(quantity)} ${unitName(unit)} delivered are worth. Check the bill or the rate.` }
  }
  return a.type === 'DELIVERY_DISPUTED'
    ? { key: `disp-${a.deliveryId}`, href, waiting: true,
        title: `Disputed ${itemName(item).toLowerCase()} delivery`, detail: `${from}: ${what}. Settle it with the supplier.` }
    : { key: `truck-${a.deliveryId}`, href, waiting: true,
        title: `${itemName(item)} delivery not checked`, detail: `${from}: ${what}, waiting since ${day(a.since)}.` }
}

/**
 * Average use per logged day of each item ("CEMENT|BAG" → 18), over the logs given (the latest week of logs).
 * Days with nothing used still count, so a slow week shows a slow rate. Drives "about N days left" on stock.
 */
export function perDayUse(logs: DailyLog[]): Map<string, number> {
  const total = new Map<string, number>()
  for (const l of logs) for (const i of l.items) total.set(`${i.item}|${i.unit}`, (total.get(`${i.item}|${i.unit}`) ?? 0) + i.quantity)
  const days = Math.max(logs.length, 1)
  return new Map([...total].map(([k, v]) => [k, Math.round((v / days) * 10) / 10]))
}
