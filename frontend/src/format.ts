/** Display helpers: Indian rupee and date formats, and plain-language names for backend codes. */
import type { AgreementStatus, AuditTarget, Category, DeliveryStatus, MilestoneStatus, OrderStatus, Payment, PaymentState, PaymentStatus, Role, Stage, StagePhase } from './api'

const inr = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 2 })

/** ₹38,00,000 (Indian digit grouping). Empty for a missing amount. */
export function rupees(amount: number | null | undefined): string {
  return amount == null ? '' : `₹${inr.format(amount)}`
}

/** A quantity without trailing zeros: 300, 4.5. */
export function qty(n: number): string {
  return inr.format(n)
}

/** "12 Oct" from an ISO date (yyyy-mm-dd or a full instant); year added when it isn't this year. */
export function day(iso: string | null | undefined): string {
  if (!iso) return ''
  const d = new Date(iso.length === 10 ? `${iso}T00:00:00` : iso)
  const sameYear = d.getFullYear() === new Date().getFullYear()
  return d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: sameYear ? undefined : 'numeric' })
}

/** Today as yyyy-mm-dd in local (India) time, for date inputs. */
export function todayIso(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** Adds days to a yyyy-mm-dd date. */
export function addDays(iso: string, days: number): string {
  const d = new Date(`${iso}T00:00:00`)
  d.setDate(d.getDate() + days)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** Whole days from a to b (yyyy-mm-dd). */
export function daysBetween(a: string, b: string): number {
  return Math.round((new Date(`${b}T00:00:00`).getTime() - new Date(`${a}T00:00:00`).getTime()) / 86_400_000)
}

export const roleName: Record<Role, string> = {
  OWNER: 'Owner', VIEWER: 'Viewer', CONTRACTOR: 'Contractor', ARCHITECT: 'Architect',
  ENGINEER: 'Engineer', SUPERVISOR: 'Supervisor', SUPPLIER: 'Supplier',
}

/** Roles that can be added as project members (suppliers are linked separately). */
export const memberRoles: Role[] = ['CONTRACTOR', 'ARCHITECT', 'ENGINEER', 'SUPERVISOR', 'VIEWER', 'OWNER']

export const phaseName: Record<StagePhase, string> = {
  PLANNING: 'Planning', STRUCTURE: 'Structure', FINISHING: 'Finishing', HANDOVER: 'Handover',
}

/** Stage codes come from the stage_template table; known ones get a short name, others are title-cased. */
const stageNames: Record<string, string> = {
  SOIL_TEST_SURVEY: 'Soil test and survey', ARCHITECTURAL_DESIGN: 'Architectural design',
  STRUCTURAL_DESIGN: 'Structural design', PLAN_APPROVAL: 'Plan approval', BOQ_ESTIMATE: 'Estimate (BOQ)',
  CONTRACT_SIGNED: 'Contract signed', SITE_PREPARATION: 'Site preparation', EXCAVATION: 'Excavation',
  FOUNDATION: 'Foundation', PLINTH_BEAM_BACKFILL: 'Plinth beam and backfill', COLUMNS: 'Columns', SLAB: 'Slab',
  BRICKWORK: 'Brickwork', ELECTRICAL_PLUMBING_CONDUITS: 'Electrical and plumbing conduits',
  PLASTERING: 'Plastering', WATERPROOFING: 'Waterproofing', FLOORING_TILING: 'Flooring and tiling',
  DOORS_WINDOWS: 'Doors and windows', PAINTING: 'Painting', FIXTURES_FITTINGS: 'Fixtures and fittings',
  SNAG_FIXING: 'Snag fixing', HANDOVER: 'Handover', DEMOLITION: 'Demolition', CIVIL_WORK: 'Civil work',
  ELECTRICAL_PLUMBING: 'Electrical and plumbing', PAINTING_FINISHING: 'Painting and finishing',
}

export function stageCodeName(code: string): string {
  return stageNames[code] ?? code.charAt(0) + code.slice(1).toLowerCase().replaceAll('_', ' ')
}

/** Floor 0 is the ground floor. */
export function floorName(floor: number | null): string {
  if (floor == null) return ''
  if (floor === 0) return 'ground floor'
  const suffix = floor === 1 ? 'st' : floor === 2 ? 'nd' : floor === 3 ? 'rd' : 'th'
  return `${floor}${suffix} floor`
}

/** "Slab, ground floor"; a stage's own name ("Borewell") wins over the standard one. */
export function stageName(s: Pick<Stage, 'stageCode' | 'floor'> & { name?: string | null }): string {
  const f = floorName(s.floor)
  const base = s.name || stageCodeName(s.stageCode)
  return f ? `${base}, ${f}` : base
}

export const orderStatusName: Record<OrderStatus, string> = {
  PLACED: 'Waiting for supplier', ACCEPTED: 'Accepted', PARTLY_DELIVERED: 'Partly delivered',
  DELIVERED: 'Delivered', REJECTED: 'Turned down', CANCELLED: 'Cancelled',
}

export const deliveryName: Record<DeliveryStatus, string> = {
  PENDING: 'Not delivered', RECORDED: 'Delivered, not checked', CONFIRMED: 'Checked', DISPUTED: 'Disputed',
}

/** Kinds of record in the history (F05). */
export const auditTargetName: Record<AuditTarget, string> = {
  PROJECT: 'Site', MEMBER: 'Person', SUPPLIER: 'Supplier', STAGE: 'Stage', MILESTONE: 'Payment terms',
  AGREEMENT: 'Agreement', ORDER: 'Order', ORDER_LINE: 'Order item', DELIVERY: 'Truck', PAYMENT: 'Payment',
  ATTACHMENT: 'File', DAILY_LOG: 'Daily log', SUPPLIER_PAGE: 'Supplier page', CATALOG_ITEM: 'Catalog item',
  CATEGORY: 'Category', RECEIPT: 'Money received', REVIEW: 'Review', STATEMENT: 'Statement link',
}

/** "BILL_SET" -> "bill set"; actions are codes from the backend, shown in plain words. */
export function auditActionName(action: string): string {
  return action.toLowerCase().replace(/_/g, ' ')
}

/** "11 Dec, 3:05 pm" (year added when not this year). */
export function dayTime(iso: string): string {
  const d = new Date(iso)
  return `${day(iso)}, ${d.toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' })}`
}

export const milestoneStatusName: Record<MilestoneStatus, string> = {
  PROPOSED: 'Being negotiated', AGREED: 'Agreed', DECLINED: 'Declined', WITHDRAWN: 'Withdrawn',
  REQUESTED: 'Payment asked', APPROVED: 'Approved for payment', REJECTED: 'Payment request rejected',
}

export const agreementStatusName: Record<AgreementStatus, string> = {
  PROPOSED: 'Being negotiated', AGREED: 'Agreed', DECLINED: 'Declined', WITHDRAWN: 'Withdrawn',
}

export const paymentStatusName: Record<PaymentStatus, string> = {
  UNPAID: 'Unpaid', ADVANCE_PAID: 'Advance paid', PARTLY_PAID: 'Partly paid', PAID: 'Paid in full',
}

/** Codes from config key payment.modes, with their display names. Unknown codes show as sent. */
export const paymentModes: [string, string][] = [['UPI', 'UPI'], ['BANK_TRANSFER', 'Bank transfer'], ['CASH', 'Cash'], ['CHEQUE', 'Cheque']]

export function modeName(code: string): string {
  return paymentModes.find(([c]) => c === code)?.[1] ?? code
}

/** Units from config key supply.units (the backend rejects others). */
export const units = ['BAG', 'KG', 'TON', 'CFT', 'BRASS', 'NOS', 'SQFT', 'RFT', 'LITRE', 'TRUCK']

/** BAG → bag, NOS → pcs, SQFT → sq ft. */
export function unitName(code: string): string {
  const special: Record<string, string> = { NOS: 'pcs', SQFT: 'sq ft', RFT: 'running ft', CFT: 'cu ft' }
  return special[code] ?? code.toLowerCase()
}

/** Item codes from config (CEMENT, BRICKS) shown as words: Cement, Bricks. */
export function itemName(code: string): string {
  return code.charAt(0) + code.slice(1).toLowerCase().replaceAll('_', ' ')
}

/** Vault categories (config `document.categories`) with their names, in the order the app offers them. */
export const documentCategories: [string, string][] = [
  ['DRAWING', 'Drawing'], ['STRUCTURAL', 'Structural'], ['APPROVAL', 'Approval'], ['AGREEMENT', 'Agreement'],
  ['REPORT', 'Report'], ['BILL', 'Bill'], ['WARRANTY', 'Warranty'], ['PHOTO', 'Photo'], ['OTHER', 'Other'],
]

export function categoryName(code: string): string {
  return documentCategories.find(([c]) => c === code)?.[1] ?? itemName(code)
}

/** 820 KB, 4.2 MB. */
export function fileSize(bytes: number): string {
  return bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

/** A payment the site recorded, as the supplier answered it. */
export const paymentStateName: Record<PaymentState, string> = {
  PENDING: 'Waiting for supplier', CONFIRMED: 'Supplier confirmed', NOT_RECEIVED: 'Supplier says not received',
}

/** A category's name from the list the backend gives (config supply.item-labels), else the code in words. */
export function categoryLabel(categories: Category[] | undefined, code: string): string {
  return categories?.find((c) => c.code === code)?.label ?? itemName(code)
}

/** ★★★★☆ for a rating, with the number for screen readers next to it. */
export function stars(rating: number | null | undefined): string {
  if (rating == null) return 'No ratings yet'
  const full = Math.round(rating)
  return `${'★'.repeat(full)}${'☆'.repeat(5 - full)} ${rating.toFixed(1)}`
}

/** One payment as a line: date, how, reference, and the supplier's note. */
export function payLine(p: Payment): string {
  return `${day(p.paidOn)}, ${modeName(p.mode)}${p.reference ? `, ${p.reference}` : ''}${p.batchId ? ', part of one lump sum' : ''}${p.ackNote ? `. ${p.ackNote}` : ''}`
}

