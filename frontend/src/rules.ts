/** Business rules the screens share: stage readiness, who answers terms, and the "Needs you" list. */
import type { Milestone, Order, Role, Stage } from './api'
import { addDays, day, itemName, qty, rupees, stageName, todayIso, unitName } from './format'

/** Day the stage may be marked done (start + wait days), or null if it has no wait. */
export function readyOn(s: Stage): string | null {
  return s.waitDays > 0 && s.startedOn ? addDays(s.startedOn, s.waitDays) : null
}

/** Terms are answered by the other side: an owner if the payee proposed, else the payee. */
export function canAnswerTerms(m: Milestone, me: number, role: Role): boolean {
  return m.proposedBy === m.payeeUserId ? role === 'OWNER' : m.payeeUserId === me
}

export interface Need { key: string; href: string; title: string; detail: string; waiting: boolean }

/**
 * What the signed-in person should act on in one project, built from data the screens already load:
 * deliveries to check, terms to answer, payment requests to approve, stages to sign off or close.
 */
export function needsFor(input: {
  projectId: number; me: number; role: Role; stages: Stage[]; milestones: Milestone[]; orders: Order[]
}): Need[] {
  const { projectId, me, role, stages, milestones, orders } = input
  const needs: Need[] = []
  const today = todayIso()

  if (role !== 'SUPPLIER' && role !== 'VIEWER') {
    for (const o of orders) {
      for (const l of o.lines.filter((l) => l.deliveryStatus === 'RECORDED')) {
        needs.push({
          key: `line-${l.id}`, href: `#/p/${projectId}/orders/${o.id}`, waiting: true,
          title: `Check the ${itemName(l.item).toLowerCase()} delivery`,
          detail: `${o.supplierName ?? o.supplierPhone} delivered${l.deliveredOn ? ` on ${day(l.deliveredOn)}` : ''}; ${qty(l.deliveredQty)} of ${qty(l.quantity)} ${unitName(l.unit)} so far. Confirm or dispute.`,
        })
      }
    }
  }

  for (const m of milestones) {
    const href = `#/p/${projectId}/money`
    if (m.status === 'PROPOSED' && canAnswerTerms(m, me, role)) {
      needs.push({ key: `m-${m.id}`, href, waiting: false, title: `Answer the terms “${m.title}”`, detail: `${rupees(m.amount)} to ${m.payeeName ?? 'payee'}.` })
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
