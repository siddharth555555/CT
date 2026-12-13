/**
 * The one place that talks to the backend. Types mirror the backend's response records;
 * every call goes through `send`, which adds the token and turns an error response
 * (RFC 9457 ProblemDetail + `code`) into an ApiError. Screens branch on `code`, never on text.
 */

export type Role = 'OWNER' | 'VIEWER' | 'CONTRACTOR' | 'ARCHITECT' | 'ENGINEER' | 'SUPERVISOR' | 'SUPPLIER'
export type ProjectType = 'NEW_BUILD' | 'RENOVATION'
export type ProjectStatus = 'PLANNING' | 'ACTIVE' | 'ON_HOLD' | 'COMPLETED'
export type StagePhase = 'PLANNING' | 'STRUCTURE' | 'FINISHING' | 'HANDOVER'
/** SKIPPED: taken out of this site's plan by the owner or site lead; can be brought back. */
export type StageStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'DONE' | 'SKIPPED'
export type MilestoneStatus = 'PROPOSED' | 'AGREED' | 'DECLINED' | 'WITHDRAWN' | 'REQUESTED' | 'APPROVED' | 'REJECTED'
export type AgreementStatus = 'PROPOSED' | 'AGREED' | 'DECLINED' | 'WITHDRAWN'
export type OrderStatus = 'PLACED' | 'ACCEPTED' | 'PARTLY_DELIVERED' | 'DELIVERED' | 'REJECTED' | 'CANCELLED'
export type DeliveryStatus = 'PENDING' | 'RECORDED' | 'CONFIRMED' | 'DISPUTED'
export type PaymentKind = 'ADVANCE' | 'PART' | 'FINAL'
export type PaymentStatus = 'UNPAID' | 'ADVANCE_PAID' | 'PARTLY_PAID' | 'PAID'
export type AttachmentPurpose = 'DELIVERY' | 'BILL' | 'SIGN_OFF' | 'PAYMENT_REQUEST' | 'DAILY_LOG' | 'DOCUMENT'
export type DocumentVisibility = 'EVERYONE' | 'ONLY_ME'

/** A photo or PDF on a delivery, bill, stage, payment request or day's log. The bytes come from `api.file`. */
export interface Attachment {
  id: number; purpose: AttachmentPurpose; fileName: string; contentType: string; sizeBytes: number
  uploadedBy: number | null; uploadedAt: string
}
/**
 * A paper in the site's document vault. `category` is a code from config (DRAWING, APPROVAL...); `latest` is
 * false once a newer version replaced it. The file itself comes from `api.file` like any attachment.
 */
export interface Document {
  id: number; title: string; category: string; notes: string | null; visibility: DocumentVisibility
  revision: number; replacesId: number | null; latest: boolean; fileName: string; contentType: string; sizeBytes: number
  uploadedBy: number; uploadedByName: string | null; uploadedAt: string; updatedAt: string
}
export interface DocumentFields { title: string; category: string; notes?: string; visibility: DocumentVisibility }
export interface User { id: number; phone: string; name: string | null }
export interface LoginResponse { token: string; expiresAt: string; user: User }
/** `siteLead`: the caller set the site up as its contractor, so may also add people and edit the site. */
export interface ProjectSummary { id: number; name: string; myRole: Role; siteLead: boolean; projectType: ProjectType | null; status: ProjectStatus | null }
export type ContractType = 'LABOUR_ONLY' | 'LABOUR_MATERIAL' | 'TURNKEY'
export interface Project {
  id: number; name: string; myRole: Role; siteLead: boolean; projectType: ProjectType; contractType: ContractType | null
  budget: number | null; contractValue: number | null; floors: number | null; status: ProjectStatus
  startDate: string | null; targetEndDate: string | null; attributes: Record<string, string>; createdAt: string
  /** What the stage plan was set up from: "Standard", a template's name, "Copy of <site>", "Empty"; null on older sites. */
  planName: string | null
}
/** `joined` is false until they log in once: the owner still needs to send the invite. */
export interface Member { memberId: number; userId: number; phone: string; name: string | null; role: Role; addedAt: string; joined: boolean }
export interface ProjectSupplier { supplierId: number; phone: string; name: string | null; items: string[]; joined: boolean; addedAt: string }
export interface MySupplier { supplierId: number; phone: string; name: string | null; items: string[]; projects: { id: number; name: string }[] }
/** `name`: the stage's own name (added or renamed); null = the standard name for its code. */
export interface Stage {
  id: number; phase: StagePhase; stageCode: string; name: string | null; floor: number | null; seq: number; role: Role
  signoffRole: Role | null; waitDays: number; status: StageStatus; startedOn: string | null
  completedOn: string | null; plannedStart: string | null; plannedEnd: string | null
  signedOffBy: number | null; signedOffAt: string | null; attachments: Attachment[]
}
/** paid counts only payments the supplier confirmed; pending = recorded and waiting for the supplier's answer. */
export interface Money { total: number | null; paid: number; pending: number; balance: number | null; status: PaymentStatus }
/** Shared by milestones and agreements: negotiated in rounds until the other side accepts. */
export interface Negotiated {
  id: number; title: string; amount: number | null; terms: string | null; roundNo: number
  proposedBy: number | null; agreedBy: number | null; agreedAt: string | null
  decidedBy: number | null; decidedAt: string | null; decisionNote: string | null; createdAt: string
}
export interface Milestone extends Negotiated {
  amount: number; payeeUserId: number; payeeName: string | null
  stageId: number | null; stageCode: string | null; stageFloor: number | null; stageName: string | null; status: MilestoneStatus
  requestedBy: number | null; money: Money | null; attachments: Attachment[]
}
export interface Agreement extends Negotiated {
  partyUserId: number; partyName: string | null; status: AgreementStatus; updatedAt: string
}
export interface TermsRound {
  id: number; roundNo: number; proposedBy: number | null; title: string; amount: number | null
  stageId: number | null; stageCode: string | null; stageFloor: number | null; stageName: string | null; terms: string | null
  note: string | null; sentAt: string
}
/** One page of a filtered list; sum is the total amount over all matches (money lists only). */
export interface Page<T> { items: T[]; total: number; page: number; size: number; sum: number | null }

/** Query for a list endpoint: search, date range (yyyy-mm-dd), order, paging and per-list filters. */
export type ListQuery = Record<string, string | number | boolean | undefined>
/** PENDING until the supplier says they got it; NOT_RECEIVED when they say they didn't. Milestone payments are always CONFIRMED. */
export type PaymentState = 'PENDING' | 'CONFIRMED' | 'NOT_RECEIVED'
export interface Payment {
  id: number; orderId: number | null; milestoneId: number | null; amount: number; paidOn: string
  mode: string; kind: PaymentKind; reference: string | null; note: string | null; recordedBy: number; recordedAt: string
  state: PaymentState; ackNote: string | null; batchId: string | null
}
/** One truck unloading (F16). latitude/longitude: where the phone was when it was recorded, if shared. */
export interface Delivery {
  id: number; quantity: number; deliveredOn: string; status: Exclude<DeliveryStatus, 'PENDING'>
  checkedBy: number | null; checkedAt: string | null; latitude: number | null; longitude: number | null
  recordedBy: number | null; recordedAt: string; attachments: Attachment[]
}
/** deliveryStatus is worked out from the trucks; attachments are the bill's files. */
export interface OrderLine {
  id: number; item: string; itemName: string | null; unit: string; quantity: number; rate: number | null; amount: number | null
  deliveredQty: number; deliveredAmount: number | null; deliveredOn: string | null; deliveryStatus: DeliveryStatus
  billNo: string | null; billDate: string | null; billAmount: number | null; billAboveDelivered: boolean
  deliveries: Delivery[]; attachments: Attachment[]
}
/** billed (sum of bill amounts) is null with no bill amounts or without access to money. */
/**
 * `boughtBy`: whose money pays for it. A contractor's order (labour + material and turnkey jobs) shows its
 * rates, bill amount, bill files and money only to him and the supplier.
 */
export interface Order {
  id: number; supplierId: number; supplierName: string | null; supplierPhone: string; status: OrderStatus
  boughtBy: 'OWNER' | 'CONTRACTOR'; notes: string | null; lines: OrderLine[]; money: Money | null; billed: number | null; payments: Payment[] | null
  placedBy: number; placedAt: string
  /** When the supplier said it will come; `late` once that day has passed with goods still to come. */
  expectedOn: string | null; late: boolean
  /** An opening balance: old dues from before CT, not a real order. */
  opening: boolean
  /** The site's address and the buyer's phone: only for the order's own supplier, once they accepted. */
  site: { name: string; address: string | null; phone: string | null } | null
}
/** inStock = delivered minus used (daily log); below zero means more was logged than delivered. */
export interface Stock { item: string; unit: string; ordered: number; delivered: number; confirmed: number; used: number; inStock: number }
export interface UsedItem { item: string; unit: string; quantity: number }
/** One day's site log (date is yyyy-mm-dd); `editable` follows config daily-log.edit-days. */
export interface DailyLog {
  id: number; date: string; note: string | null; items: UsedItem[]; attachments: Attachment[]; editable: boolean
  loggedBy: number | null; updatedBy: number | null; updatedAt: string
}

export type AlertType = 'OVERUSED' | 'DELIVERY_DISPUTED' | 'DELIVERY_UNCONFIRMED' | 'BILL_ABOVE_DELIVERED'
  | 'ORDER_LATE' | 'PAYMENT_NOT_RECEIVED' | 'RECEIPT_WAITING'
/**
 * A mismatch for the owner (F23). Order fields are set on truck and bill alerts; deliveryId on truck alerts;
 * amount (rupees above the delivered value) on bill alerts.
 */
export interface Alert {
  type: AlertType; item: string | null; unit: string | null; quantity: number | null; orderId: number | null; lineId: number | null
  deliveryId: number | null; supplierName: string | null; since: string | null; amount: number | null
}
/** One day on site (F24). payments/paidTotal are null without VIEW_PAYMENTS. */
export interface Summary {
  date: string; log: DailyLog | null
  /** Trucks that arrived that day. */
  deliveries: { orderId: number; lineId: number; deliveryId: number; supplierName: string | null; item: string; unit: string; quantity: number; status: DeliveryStatus }[]
  stages: { id: number; stageCode: string; name: string | null; floor: number | null; status: StageStatus; started: boolean; finished: boolean }[]
  payments: Payment[] | null; paidTotal: number | null; alerts: Alert[]
}

export type AuditTarget = 'PROJECT' | 'MEMBER' | 'SUPPLIER' | 'STAGE' | 'MILESTONE' | 'AGREEMENT' | 'ORDER'
  | 'ORDER_LINE' | 'DELIVERY' | 'PAYMENT' | 'ATTACHMENT' | 'DAILY_LOG'
  | 'SUPPLIER_PAGE' | 'CATALOG_ITEM' | 'CATEGORY' | 'RECEIPT' | 'REVIEW' | 'STATEMENT'
/** One entry in the project's history (F05). byName is null for changes made by the system. */
export interface AuditEvent {
  id: number; target: AuditTarget; targetId: number; action: string; detail: string | null
  byUserId: number | null; byName: string | null; at: string
}

/** What the logged-in person sees first: one card per site, their supplier side, and what they may open. */
export interface Home {
  name: string | null; admin: boolean; market: boolean; unread: number
  sites: {
    id: number; name: string; role: Role; side: 'OWNER' | 'CONTRACTOR' | null; status: string
    openOrders: number; lateOrders: number; paid: number | null; pending: number | null; due: number | null
    receiptsWaiting: number; notReceived: number
  }[]
  supplier: {
    id: number; businessName: string | null; listed: boolean; hiddenReason: string | null
    newOrders: number; toDeliver: number; toConfirm: number; due: number
  } | null
}
export interface Category { code: string; label: string }
export interface CatalogItem {
  id: number; category: string; categoryLabel: string; name: string; unit: string; rate: number | null
  minQty: number | null; deliveryNote: string | null; leadTimeDays: number | null; rateUpdatedAt: string
}
export interface CatalogItemBody {
  category: string; name: string; unit: string; rate?: number; minQty?: number; deliveryNote?: string; leadTimeDays?: number
}
/** A supplier's own page. `missing` lists, in plain words, what is still needed before it can go live. */
export interface SupplierProfile {
  id: number; phone: string; businessName: string | null; city: string | null; about: string | null; gstNo: string | null
  leadTimeDays: number | null; minOrderText: string | null; deliveryChargeText: string | null; citywide: boolean
  pincodes: string[]; listed: boolean; hidden: boolean; hiddenReason: string | null; items: CatalogItem[]
  rating: number | null; reviewCount: number; missing: string[]
}
export interface SupplierProfileBody {
  businessName: string; city?: string; about?: string; gstNo?: string; leadTimeDays?: number
  minOrderText?: string; deliveryChargeText?: string; citywide: boolean; pincodes: string[]
}
export interface MarketCard {
  id: number; businessName: string; city: string | null; categories: string[]; priceFrom: number | null
  priceUnit: string | null; priceItem: string | null; rating: number | null; reviewCount: number
  leadTimeDays: number | null; deliversHere: boolean | null; rateUpdatedAt: string | null; onMySites: boolean
}
export interface MarketSupplier {
  id: number; businessName: string; city: string | null; about: string | null; gstNo: string | null
  leadTimeDays: number | null; minOrderText: string | null; deliveryChargeText: string | null; citywide: boolean
  pincodes: string[]; phone: string | null; items: CatalogItem[]; rating: number | null; reviewCount: number
  reviews: { rating: number; comment: string | null; reply: string | null; at: string }[]
  /** The caller's sites where they may add suppliers. */
  sites: { id: number; name: string; added: boolean; deliversHere: boolean | null }[]
}
export interface Review {
  id: number; orderId: number; projectName: string; rating: number; comment: string | null; reply: string | null
  repliedAt: string | null; at: string
}
export interface Receipt {
  id: number; projectId: number; projectName: string; orderId: number; supplierId: number; supplierName: string
  amount: number; receivedOn: string; mode: string; reference: string | null; note: string | null
  status: 'PENDING' | 'CONFIRMED' | 'REJECTED'; paymentId: number | null; decisionNote: string | null; at: string
}
/** due = delivered minus confirmed paid. */
export interface DealerTotals { ordered: number; delivered: number; paid: number; pending: number; disputed: number; due: number }
export interface DealerSummary { supplierId: number; name: string; phone: string; orders: number; sites: string[]; totals: DealerTotals }
export interface DealerOrder {
  projectId: number; projectName: string; orderId: number; placedAt: string; expectedOn: string | null
  status: OrderStatus; opening: boolean; items: string; totals: DealerTotals; payable: number; payments: Payment[]
}
export interface DealerAccount { supplierId: number; name: string; phone: string; totals: DealerTotals; orders: DealerOrder[] }
export interface Statement { dealerName: string; madeAt: string; expiresAt: string; totals: DealerTotals; orders: DealerOrder[] }
export interface SupplierTally {
  totals: DealerTotals; waiting: number
  sites: { projectId: number; projectName: string; orders: number; totals: DealerTotals }[]
}
export interface Sales {
  groupBy: string; total: number; quiet: string[]
  rows: { key: string; label: string; orders: number; ordered: number; delivered: number }[]
}
export interface Notification { id: number; type: string; title: string; link: string | null; read: boolean; at: string }
export interface AdminSupplier {
  id: number; businessName: string | null; phone: string; city: string | null; listed: boolean; hidden: boolean
  hiddenReason: string | null; items: number; rating: number | null; reviewCount: number; reports: number; listedAt: string | null
}

/** An error answer from the backend. `code` comes from the backend's ErrorCode enum. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.status = status
    this.code = code
  }
}

const TOKEN_KEY = 'ct.token'
const USER_KEY = 'ct.user'

/** Stored login; localStorage can throw (private mode), so every access is guarded. */
export const session = {
  token(): string | null {
    try { return localStorage.getItem(TOKEN_KEY) } catch { return null }
  },
  user(): User | null {
    try {
      const raw = localStorage.getItem(USER_KEY)
      return raw ? (JSON.parse(raw) as User) : null
    } catch { return null }
  },
  save(login: LoginResponse) {
    try {
      localStorage.setItem(TOKEN_KEY, login.token)
      localStorage.setItem(USER_KEY, JSON.stringify(login.user))
    } catch { /* stays logged in for this tab only */ }
  },
  clear() {
    try {
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
    } catch { /* nothing stored */ }
  },
}

/** Fired when the backend says the token is no longer valid, so the app can show login. */
export const SESSION_ENDED = 'ct:session-ended'

/**
 * Where the backend lives. Empty in dev: /api goes through the Vite proxy. The hosted build sets
 * VITE_API_URL to the backend's public URL (that origin must be in the backend's APP_CORS_ORIGINS).
 */
const API_BASE = (import.meta.env.VITE_API_URL ?? '').replace(/\/+$/, '') || '/api'

/** Sends a JSON body, or a FormData body as multipart (the browser sets its boundary). */
async function send(method: string, path: string, body?: unknown): Promise<Response> {
  const headers: Record<string, string> = {}
  const token = session.token()
  if (token) headers.Authorization = `Bearer ${token}`
  const multipart = body instanceof FormData
  if (body !== undefined && !multipart) headers['Content-Type'] = 'application/json'

  let res: Response
  try {
    res = await fetch(`${API_BASE}${path}`, { method, headers, body: multipart ? body : body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    throw new ApiError(0, 'NETWORK', 'Can’t reach the server. Check your connection and try again.')
  }
  if (res.ok) return res

  const text = await res.text()
  let data: { code?: string; detail?: string; errors?: string[] } | undefined
  try { data = text ? JSON.parse(text) : undefined } catch { /* e.g. a proxy's HTML error page */ }
  if (res.status === 401 && token) {
    session.clear()
    window.dispatchEvent(new Event(SESSION_ENDED))
  }
  // Validation errors list each field problem, e.g. "otp must be 4 to 8 digits".
  const details = (data?.errors ?? []) as string[]
  const message = details.length ? details.join('. ') : (data?.detail ?? 'Something went wrong. Try again.')
  throw new ApiError(res.status, data?.code ?? 'UNKNOWN', message)
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await send(method, path, body)
  if (res.status === 204) return undefined as T
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

/** One file as a multipart body. */
function upload(file: Blob, name: string): FormData {
  const form = new FormData()
  form.append('file', file, name)
  return form
}

const p = (projectId: number) => `/projects/${projectId}`

/** "?q=x&status=A,B" from a query, skipping empty values. */
function qs(query: ListQuery = {}): string {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== '' && value !== false) params.set(key, String(value))
  }
  const text = params.toString()
  return text ? `?${text}` : ''
}

export type CodePurpose = 'LOGIN' | 'SIGNUP'
export interface OtpSent { codeLength: number; resendInSeconds: number; expiresInMinutes: number }
export type TermsAction = 'accept' | 'decline' | 'withdraw'
export interface DeliveryBody { quantity: number; deliveredOn?: string; latitude?: number; longitude?: number; billNo?: string; billDate?: string; billAmount?: number }
/** Where a new site's stage plan comes from. */
export type PlanSource = 'STANDARD' | 'TEMPLATE' | 'SITE' | 'EMPTY'
/** One of the logged-in person's saved stage plans. */
export interface StageTemplate { name: string; projectType: ProjectType; stages: number }
/** A stage to add (floor and afterStageId used on add only) or a stage's new details. */
export interface StageBody { name: string; role: Role; signoffRole?: Role; waitDays: number; floor?: number; afterStageId?: number }
export interface MilestoneBody { title: string; amount: number; payeeUserId: number; stageId?: number; terms?: string; note?: string }
export interface AgreementBody { partyUserId?: number; title: string; terms: string; amount?: number; note?: string }

/** Every backend endpoint the app uses, grouped by feature. */
export const api = {
  /**
   * Texts a code to the phone (step one of log in or sign up). The backend checks the number first:
   * ACCOUNT_NOT_FOUND for LOGIN, ACCOUNT_EXISTS for SIGNUP, and then sends nothing.
   */
  sendOtp: (phone: string, purpose: CodePurpose) => request<OtpSent>('POST', '/auth/otp/send', { phone, purpose }),
  login: (phone: string, otp: string) => request<LoginResponse>('POST', '/auth/login', { phone, otp }),
  signup: (name: string, phone: string, otp: string) =>
    request<LoginResponse>('POST', '/auth/signup', { name, phone, otp }),
  /** Sets the logged-in person's own name. */
  updateMe: (name: string) => request<User>('PUT', '/me', { name }),

  projects: () => request<ProjectSummary[]>('GET', '/projects'),
  project: (id: number) => request<Project>('GET', p(id)),
  /** myRole CONTRACTOR sets the site up as its contractor, with the owner invited by phone if given. */
  createProject: (body: {
    name: string; projectType: ProjectType; floors?: number; contractValue?: number; contractType?: ContractType
    myRole?: 'OWNER' | 'CONTRACTOR'; ownerPhone?: string; ownerName?: string
    planSource?: PlanSource; planTemplate?: string; planFromProjectId?: number
  }) =>
    request<Project>('POST', '/projects', body),
  startProject: (id: number) => request<Project>('POST', `${p(id)}/start`),
  members: (id: number) => request<Member[]>('GET', `${p(id)}/members`),
  addMember: (id: number, body: { phone: string; name?: string; role: Role }) =>
    request<Member>('POST', `${p(id)}/members`, body),

  suppliers: (id: number) => request<ProjectSupplier[]>('GET', `${p(id)}/suppliers`),
  addSupplier: (id: number, body: { phone: string; name?: string; items: string[] }) =>
    request<ProjectSupplier>('POST', `${p(id)}/suppliers`, body),
  mySupplier: () => request<MySupplier>('GET', '/me/supplier'),

  stages: (id: number) => request<Stage[]>('GET', `${p(id)}/stages`),
  setStageStatus: (id: number, stageId: number, status: StageStatus) =>
    request<Stage>('PUT', `${p(id)}/stages/${stageId}`, { status }),
  signOff: (id: number, stageId: number) => request<Stage>('POST', `${p(id)}/stages/${stageId}/sign-off`),
  /** Owner or site lead: fit the plan to the job. Remove marks the stage SKIPPED; restore brings it back. */
  addStage: (id: number, body: StageBody) => request<Stage>('POST', `${p(id)}/stages`, body),
  editStage: (id: number, stageId: number, body: StageBody) => request<Stage>('PUT', `${p(id)}/stages/${stageId}/details`, body),
  removeStage: (id: number, stageId: number) => request<Stage>('DELETE', `${p(id)}/stages/${stageId}`),
  restoreStage: (id: number, stageId: number) => request<Stage>('POST', `${p(id)}/stages/${stageId}/restore`),
  moveStage: (id: number, stageId: number, way: 'up' | 'down') => request<Stage>('POST', `${p(id)}/stages/${stageId}/move-${way}`),
  /** Saves this site's plan as one of the caller's own templates. */
  saveTemplate: (id: number, name: string) => request<StageTemplate>('POST', `${p(id)}/stages/save-as-template`, { name }),
  myTemplates: () => request<StageTemplate[]>('GET', '/me/stage-templates'),
  renameTemplate: (name: string, newName: string) =>
    request<StageTemplate>('PUT', `/me/stage-templates/${encodeURIComponent(name)}`, { name: newName }),
  deleteTemplate: (name: string) => request<void>('DELETE', `/me/stage-templates/${encodeURIComponent(name)}`),

  milestones: (id: number, query?: ListQuery) => request<Page<Milestone>>('GET', `${p(id)}/milestones${qs(query)}`),
  milestone: (id: number, milestoneId: number) => request<Milestone>('GET', `${p(id)}/milestones/${milestoneId}`),
  proposeMilestone: (id: number, body: MilestoneBody) => request<Milestone>('POST', `${p(id)}/milestones`, body),
  counterMilestone: (id: number, milestoneId: number, body: MilestoneBody) =>
    request<Milestone>('POST', `${p(id)}/milestones/${milestoneId}/counter`, body),
  /** accept / decline / withdraw (terms), request (payee asks), approve / reject (owner). */
  milestoneAction: (id: number, milestoneId: number, action: TermsAction | 'request' | 'approve' | 'reject', note?: string) =>
    request<Milestone>('POST', `${p(id)}/milestones/${milestoneId}/${action}`, note ? { note } : undefined),
  milestoneRounds: (id: number, milestoneId: number) => request<TermsRound[]>('GET', `${p(id)}/milestones/${milestoneId}/rounds`),

  agreements: (id: number, query?: ListQuery) => request<Page<Agreement>>('GET', `${p(id)}/agreements${qs(query)}`),
  agreement: (id: number, agreementId: number) => request<Agreement>('GET', `${p(id)}/agreements/${agreementId}`),
  proposeAgreement: (id: number, body: AgreementBody) => request<Agreement>('POST', `${p(id)}/agreements`, body),
  counterAgreement: (id: number, agreementId: number, body: AgreementBody) =>
    request<Agreement>('POST', `${p(id)}/agreements/${agreementId}/counter`, body),
  agreementAction: (id: number, agreementId: number, action: TermsAction, note?: string) =>
    request<Agreement>('POST', `${p(id)}/agreements/${agreementId}/${action}`, note ? { note } : undefined),
  agreementRounds: (id: number, agreementId: number) => request<TermsRound[]>('GET', `${p(id)}/agreements/${agreementId}/rounds`),

  orders: (id: number, query?: ListQuery) => request<Page<Order>>('GET', `${p(id)}/orders${qs(query)}`),
  order: (id: number, orderId: number) => request<Order>('GET', `${p(id)}/orders/${orderId}`),
  placeOrder: (id: number, body: { supplierId: number; notes?: string; expectedOn?: string; lines: { item: string; itemName?: string; unit: string; quantity: number; rate?: number }[] }) =>
    request<Order>('POST', `${p(id)}/orders`, body),
  orderAction: (id: number, orderId: number, action: 'accept' | 'reject' | 'cancel') =>
    request<Order>('POST', `${p(id)}/orders/${orderId}/${action}`),
  /** The supplier accepts and says when it will come (blank keeps the date the site asked for). */
  acceptOrder: (id: number, orderId: number, expectedOn?: string) =>
    request<Order>('POST', `${p(id)}/orders/${orderId}/accept`, expectedOn ? { expectedOn } : undefined),
  /** One truck; latitude/longitude both or neither. */
  recordDelivery: (id: number, orderId: number, lineId: number, body: DeliveryBody) =>
    request<Order>('POST', `${p(id)}/orders/${orderId}/lines/${lineId}/delivery`, body),
  /** A truck logged as it arrives, with no order before: makes the order and the truck in one step. */
  truckArrived: (id: number, body: { supplierId: number; item: string; unit: string; rate?: number; delivery: DeliveryBody }) =>
    request<Order>('POST', `${p(id)}/deliveries`, body),
  /** A recount of one truck; it goes back to the site for checking. */
  correctDelivery: (id: number, orderId: number, deliveryId: number, quantity: number) =>
    request<Order>('PUT', `${p(id)}/orders/${orderId}/deliveries/${deliveryId}`, { quantity }),
  checkDelivery: (id: number, orderId: number, deliveryId: number, ok: boolean) =>
    request<Order>('POST', `${p(id)}/orders/${orderId}/deliveries/${deliveryId}/${ok ? 'confirm' : 'dispute'}`),
  setBill: (id: number, orderId: number, lineId: number, body: { billNo: string; billDate?: string; billAmount?: number }) =>
    request<Order>('PUT', `${p(id)}/orders/${orderId}/lines/${lineId}/bill`, body),
  stock: (id: number) => request<Stock[]>('GET', `${p(id)}/stock`),

  /** The day's log, or null when nothing was logged that day. */
  dailyLog: (id: number, date: string) => request<DailyLog>('GET', `${p(id)}/daily-logs/${date}`)
    .catch((e: unknown) => { if (e instanceof ApiError && e.code === 'DAILY_LOG_NOT_FOUND') return null; throw e }),
  dailyLogs: (id: number, query?: ListQuery) => request<Page<DailyLog>>('GET', `${p(id)}/daily-logs${qs(query)}`),
  /** Replaces the whole day. */
  saveDailyLog: (id: number, date: string, body: { items: UsedItem[]; note?: string }) =>
    request<DailyLog>('PUT', `${p(id)}/daily-logs/${date}`, body),

  alerts: (id: number) => request<Alert[]>('GET', `${p(id)}/alerts`),
  summary: (id: number, date?: string) => request<Summary>('GET', `${p(id)}/summary${qs({ date })}`),

  /** The dealer's bill on an order line. */
  addBillFile: (id: number, orderId: number, lineId: number, file: Blob, name: string) =>
    request<Attachment>('POST', `${p(id)}/orders/${orderId}/lines/${lineId}/attachments`, upload(file, name)),
  /** A photo of one truck arriving. */
  addDeliveryFile: (id: number, orderId: number, deliveryId: number, file: Blob, name: string) =>
    request<Attachment>('POST', `${p(id)}/orders/${orderId}/deliveries/${deliveryId}/attachments`, upload(file, name)),
  addStageFile: (id: number, stageId: number, file: Blob, name: string) =>
    request<Attachment>('POST', `${p(id)}/stages/${stageId}/attachments`, upload(file, name)),
  addMilestoneFile: (id: number, milestoneId: number, file: Blob, name: string) =>
    request<Attachment>('POST', `${p(id)}/milestones/${milestoneId}/attachments`, upload(file, name)),
  addDailyLogFile: (id: number, date: string, file: Blob, name: string) =>
    request<Attachment>('POST', `${p(id)}/daily-logs/${date}/attachments`, upload(file, name)),
  removeFile: (id: number, attachmentId: number) => request<void>('DELETE', `${p(id)}/attachments/${attachmentId}`),
  /** The file's bytes; images can't use a plain <img src> because the API needs the token. */
  file: (id: number, attachmentId: number) => send('GET', `${p(id)}/attachments/${attachmentId}/file`).then((r) => r.blob()),

  /** The site's document vault: q, category=A,B, uploadedBy, allVersions, from/to (upload date), sort. */
  documents: (id: number, query?: ListQuery) => request<Page<Document>>('GET', `${p(id)}/documents${qs(query)}`),
  /** A new document, or a new version of `replaces`. */
  addDocument: (id: number, fields: DocumentFields & { replaces?: number }, file: Blob, name: string) => {
    const form = upload(file, name)
    for (const [key, value] of Object.entries(fields)) if (value !== undefined && value !== '') form.append(key, String(value))
    return request<Document>('POST', `${p(id)}/documents`, form)
  },
  updateDocument: (id: number, documentId: number, fields: DocumentFields) =>
    request<Document>('PUT', `${p(id)}/documents/${documentId}`, fields),
  /** Every version, newest first. Remove a document with `removeFile`. */
  documentVersions: (id: number, documentId: number) => request<Document[]>('GET', `${p(id)}/documents/${documentId}/versions`),

  /** The project's history, newest first (owner only). */
  history: (id: number, query?: ListQuery) => request<Page<AuditEvent>>('GET', `${p(id)}/history${qs(query)}`),

  payments: (id: number, query?: ListQuery) => request<Page<Payment>>('GET', `${p(id)}/payments${qs(query)}`),
  recordPayment: (id: number, body: { orderId?: number; milestoneId?: number; amount: number; mode: string; kind: PaymentKind; paidOn?: string; reference?: string }) =>
    request<Payment>('POST', `${p(id)}/payments`, body),
  /** The supplier's answer on a payment the site recorded. */
  answerPayment: (id: number, paymentId: number, got: boolean, note?: string) =>
    request<Payment>('POST', `${p(id)}/payments/${paymentId}/${got ? 'confirm' : 'not-received'}`, note ? { note } : undefined),
  /** The supplier records money they got; the buyer confirms it. */
  addReceipt: (id: number, orderId: number, body: { amount: number; mode: string; receivedOn?: string; reference?: string; note?: string }) =>
    request<Receipt>('POST', `${p(id)}/orders/${orderId}/receipts`, body),
  receipts: (id: number, query?: ListQuery) => request<Receipt[]>('GET', `${p(id)}/receipts${qs(query)}`),
  decideReceipt: (id: number, receiptId: number, ok: boolean, note?: string) =>
    request<Receipt>('POST', `${p(id)}/receipts/${receiptId}/${ok ? 'confirm' : 'reject'}`, note ? { note } : undefined),
  openingBalance: (id: number, supplierId: number, body: { amount: number; note?: string }) =>
    request<Order>('POST', `${p(id)}/suppliers/${supplierId}/opening-balance`, body),

  home: () => request<Home>('GET', '/me/home'),
  categories: () => request<Category[]>('GET', '/categories'),

  /** Supplier's own page. */
  becomeSupplier: () => request<SupplierProfile>('POST', '/me/supplier'),
  supplierProfile: () => request<SupplierProfile>('GET', '/me/supplier/profile'),
  saveSupplierProfile: (body: SupplierProfileBody) => request<SupplierProfile>('PUT', '/me/supplier/profile', body),
  addListing: (body: CatalogItemBody) => request<CatalogItem>('POST', '/me/supplier/listings', body),
  updateListing: (itemId: number, body: CatalogItemBody) => request<CatalogItem>('PUT', `/me/supplier/listings/${itemId}`, body),
  removeListing: (itemId: number) => request<void>('DELETE', `/me/supplier/listings/${itemId}`),
  publish: (live: boolean) => request<SupplierProfile>('POST', `/me/supplier/${live ? 'publish' : 'unpublish'}`),
  supplierReviews: () => request<Review[]>('GET', '/me/supplier/reviews'),
  replyReview: (reviewId: number, reply: string) => request<Review>('POST', `/me/supplier/reviews/${reviewId}/reply`, { reply }),
  supplierTally: () => request<SupplierTally>('GET', '/me/supplier/tally'),
  supplierPayments: (state?: PaymentState) => request<DealerOrder[]>('GET', `/me/supplier/payments${qs({ state })}`),
  sales: (query: { groupBy: string; from?: string; to?: string }) => request<Sales>('GET', `/me/supplier/sales${qs(query)}`),

  /** Marketplace (owners and contractors). */
  market: (query: { category?: string; q?: string; projectId?: number; pincode?: string; sort?: string }) =>
    request<MarketCard[]>('GET', `/market/suppliers${qs(query)}`),
  marketSupplier: (supplierId: number) => request<MarketSupplier>('GET', `/market/suppliers/${supplierId}`),
  addFromMarket: (id: number, supplierId: number) => request<ProjectSupplier>('POST', `${p(id)}/market/suppliers/${supplierId}/add`),
  reportSupplier: (supplierId: number, reason: string) => request<void>('POST', `/market/suppliers/${supplierId}/report`, { reason }),

  review: (id: number, orderId: number) => request<Review | undefined>('GET', `${p(id)}/orders/${orderId}/review`),
  rate: (id: number, orderId: number, body: { rating: number; comment?: string }) =>
    request<Review>('PUT', `${p(id)}/orders/${orderId}/review`, body),

  /** Dealer accounts across the caller's sites. */
  dealers: () => request<DealerSummary[]>('GET', '/me/dealers'),
  dealer: (supplierId: number) => request<DealerAccount>('GET', `/me/dealers/${supplierId}`),
  lumpSum: (supplierId: number, body: { amount: number; mode: string; paidOn?: string; reference?: string; note?: string; projectId?: number }) =>
    request<{ batchId: string; parts: Payment[] }>('POST', `/me/dealers/${supplierId}/lump-sum`, body),
  shareStatement: (supplierId: number) =>
    request<{ token: string; path: string; expiresAt: string }>('POST', `/me/dealers/${supplierId}/statement`),
  /** Opens without login. */
  statement: (token: string) => request<Statement>('GET', `/statements/${encodeURIComponent(token)}`),

  notifications: (page = 0) => request<Page<Notification>>('GET', `/me/notifications${qs({ page })}`),
  unreadCount: () => request<{ count: number }>('GET', '/me/notifications/unread-count'),
  readNotification: (notificationId: number) => request<void>('POST', `/me/notifications/${notificationId}/read`),
  readAllNotifications: () => request<void>('POST', '/me/notifications/read-all'),
  pushKey: () => request<{ key: string | null }>('GET', '/me/push-key'),
  subscribePush: (body: { endpoint: string; p256dh: string; auth: string }) => request<void>('POST', '/me/push-subscriptions', body),

  /** CT admins only. */
  saveCategory: (body: Category) => request<Category[]>('POST', '/admin/categories', body),
  adminSuppliers: () => request<AdminSupplier[]>('GET', '/admin/suppliers'),
  hideSupplier: (supplierId: number, reason: string) => request<void>('POST', `/admin/suppliers/${supplierId}/hide`, { reason }),
  unhideSupplier: (supplierId: number) => request<void>('POST', `/admin/suppliers/${supplierId}/unhide`),
  reports: (query?: ListQuery) => request<Page<AuditEvent>>('GET', `/admin/reports${qs(query)}`),
  adminAudit: (query?: ListQuery) => request<Page<AuditEvent>>('GET', `/admin/audit${qs(query)}`),
}
