/**
 * The one place that talks to the backend. Types mirror the backend's response records;
 * every call goes through `request`, which adds the token and turns an error response
 * (RFC 9457 ProblemDetail + `code`) into an ApiError. Screens branch on `code`, never on text.
 */

export type Role = 'OWNER' | 'VIEWER' | 'CONTRACTOR' | 'ARCHITECT' | 'ENGINEER' | 'SUPERVISOR' | 'SUPPLIER'
export type ProjectType = 'NEW_BUILD' | 'RENOVATION'
export type ProjectStatus = 'PLANNING' | 'ACTIVE' | 'ON_HOLD' | 'COMPLETED'
export type StagePhase = 'PLANNING' | 'STRUCTURE' | 'FINISHING' | 'HANDOVER'
export type StageStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'DONE'
export type MilestoneStatus = 'PROPOSED' | 'AGREED' | 'DECLINED' | 'REQUESTED' | 'APPROVED' | 'REJECTED'
export type OrderStatus = 'PLACED' | 'ACCEPTED' | 'PARTLY_DELIVERED' | 'DELIVERED' | 'REJECTED' | 'CANCELLED'
export type DeliveryStatus = 'PENDING' | 'RECORDED' | 'CONFIRMED' | 'DISPUTED'
export type PaymentKind = 'ADVANCE' | 'PART' | 'FINAL'
export type PaymentStatus = 'UNPAID' | 'ADVANCE_PAID' | 'PARTLY_PAID' | 'PAID'

export interface User { id: number; phone: string; name: string | null }
export interface LoginResponse { token: string; expiresAt: string; user: User }
export interface ProjectSummary { id: number; name: string; myRole: Role; projectType: ProjectType | null; status: ProjectStatus | null }
export interface Project {
  id: number; name: string; myRole: Role; projectType: ProjectType; contractType: string | null
  budget: number | null; contractValue: number | null; floors: number | null; status: ProjectStatus
  startDate: string | null; targetEndDate: string | null; attributes: Record<string, string>; createdAt: string
}
export interface Member { memberId: number; userId: number; phone: string; name: string | null; role: Role; addedAt: string }
export interface ProjectSupplier { supplierId: number; phone: string; name: string | null; items: string[]; registered: boolean; addedAt: string }
export interface MySupplier { supplierId: number; phone: string; name: string | null; items: string[]; projects: { id: number; name: string }[] }
export interface Stage {
  id: number; phase: StagePhase; stageCode: string; floor: number | null; seq: number; role: Role
  signoffRole: Role | null; waitDays: number; status: StageStatus; startedOn: string | null
  completedOn: string | null; plannedStart: string | null; plannedEnd: string | null
  signedOffBy: number | null; signedOffAt: string | null
}
export interface Money { total: number | null; paid: number; balance: number | null; status: PaymentStatus }
export interface Milestone {
  id: number; title: string; amount: number; payeeUserId: number | null; payeeName: string | null
  stageId: number | null; stageCode: string | null; stageFloor: number | null; status: MilestoneStatus
  proposedBy: number; agreedBy: number | null; requestedBy: number | null; decidedBy: number | null
  decisionNote: string | null; money: Money | null
}
export interface Payment {
  id: number; orderId: number | null; milestoneId: number | null; amount: number; paidOn: string
  mode: string; kind: PaymentKind; reference: string | null; note: string | null; recordedBy: number; recordedAt: string
}
export interface OrderLine {
  id: number; item: string; unit: string; quantity: number; rate: number | null; amount: number | null
  deliveredQty: number; deliveredOn: string | null; deliveryStatus: DeliveryStatus
  confirmedBy: number | null; confirmedAt: string | null; billNo: string | null; billDate: string | null
}
export interface Order {
  id: number; supplierId: number; supplierName: string | null; supplierPhone: string; status: OrderStatus
  notes: string | null; lines: OrderLine[]; money: Money | null; payments: Payment[] | null; placedBy: number; placedAt: string
}
export interface Stock { item: string; unit: string; ordered: number; delivered: number; confirmed: number }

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

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = {}
  const token = session.token()
  if (token) headers.Authorization = `Bearer ${token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'

  let res: Response
  try {
    res = await fetch(`/api${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    throw new ApiError(0, 'NETWORK', 'Can’t reach the server. Check your connection and try again.')
  }
  if (res.status === 204) return undefined as T
  const text = await res.text()
  const data = text ? JSON.parse(text) : undefined
  if (res.ok) return data as T

  if (res.status === 401 && token) {
    session.clear()
    window.dispatchEvent(new Event(SESSION_ENDED))
  }
  // Validation errors list each field problem, e.g. "otp must be 4 to 8 digits".
  const details = (data?.errors ?? []) as string[]
  const message = details.length ? details.join('. ') : (data?.detail ?? 'Something went wrong. Try again.')
  throw new ApiError(res.status, data?.code ?? 'UNKNOWN', message)
}

const p = (projectId: number) => `/projects/${projectId}`

/** Every backend endpoint the app uses, grouped by feature. */
export const api = {
  login: (phone: string, otp: string, name?: string) =>
    request<LoginResponse>('POST', '/auth/login', { phone, otp, name: name || undefined }),

  projects: () => request<ProjectSummary[]>('GET', '/projects'),
  project: (id: number) => request<Project>('GET', p(id)),
  createProject: (body: { name: string; projectType: ProjectType; floors?: number; contractValue?: number }) =>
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

  milestones: (id: number) => request<Milestone[]>('GET', `${p(id)}/milestones`),
  proposeMilestone: (id: number, body: { title: string; amount: number; payeeUserId: number; stageId?: number }) =>
    request<Milestone>('POST', `${p(id)}/milestones`, body),
  milestoneAction: (id: number, milestoneId: number, action: 'accept' | 'decline' | 'request' | 'approve' | 'reject') =>
    request<Milestone>('POST', `${p(id)}/milestones/${milestoneId}/${action}`),

  orders: (id: number) => request<Order[]>('GET', `${p(id)}/orders`),
  order: (id: number, orderId: number) => request<Order>('GET', `${p(id)}/orders/${orderId}`),
  placeOrder: (id: number, body: { supplierId: number; notes?: string; lines: { item: string; unit: string; quantity: number; rate?: number }[] }) =>
    request<Order>('POST', `${p(id)}/orders`, body),
  orderAction: (id: number, orderId: number, action: 'accept' | 'reject' | 'cancel') =>
    request<Order>('POST', `${p(id)}/orders/${orderId}/${action}`),
  recordDelivery: (id: number, orderId: number, lineId: number, body: { quantity: number; deliveredOn?: string; billNo?: string }) =>
    request<Order>('POST', `${p(id)}/orders/${orderId}/lines/${lineId}/delivery`, body),
  checkDelivery: (id: number, orderId: number, lineId: number, ok: boolean) =>
    request<Order>('POST', `${p(id)}/orders/${orderId}/lines/${lineId}/${ok ? 'confirm' : 'dispute'}`),
  stock: (id: number) => request<Stock[]>('GET', `${p(id)}/stock`),

  payments: (id: number) => request<Payment[]>('GET', `${p(id)}/payments`),
  recordPayment: (id: number, body: { orderId?: number; milestoneId?: number; amount: number; mode: string; kind: PaymentKind; paidOn?: string; reference?: string }) =>
    request<Payment>('POST', `${p(id)}/payments`, body),
}
