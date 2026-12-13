/**
 * App shell: login gate, the navy sidebar (laptop; the phone's top bar and tabs are in Page) and hash routes.
 *   #/                         your sites
 *   #/supplier                 supplier's own orders across sites
 *   #/p/:id                    project overview          #/p/:id/stages[/:stageId]
 *   #/p/:id/log?date=          daily "used today" log
 *   #/p/:id/orders[/:orderId]  orders and stock          #/p/:id/money?view=agreements|terms|ledger
 *   #/p/:id/agreements/:id     one agreement             #/p/:id/terms/:id   one set of payment terms
 *   #/p/:id/docs               the site's document vault (drawings, approvals, bills...)
 *   #/p/:id/history            the site's history of changes (owner)
 *   #/alerts                   the bell: what happened for you
 *   #/market[/:supplierId]     find suppliers (owners and contractors)
 *   #/dealers[/:supplierId]    dealer accounts across your sites: lump sum, statement link
 *   #/supplier/page|payments|sales|reviews   a supplier's own page and books
 *   #/admin?view=              CT admin: categories, supplier pages, reports, audit log
 *   #/statement/:token         a shared dealer statement; opens without login
 * List filters live in the query after "?" (see filters.tsx).
 */
import { useEffect, useState } from 'react'
import { api, session, SESSION_ENDED, type Home, type ProjectSummary, type User } from './api'
import { ShellContext, useLoad, useRoute, type Route, type Shell } from './hooks'
import { Loading } from './ui'
import { managesSite } from './rules'
import { Icon, Logo, SiteSelect, type IconName } from './shell'
import Login from './screens/Login'
import Sites from './screens/Sites'
import DailyLog from './screens/DailyLog'
import Overview from './screens/Overview'
import Stages from './screens/Stages'
import StageDetail from './screens/StageDetail'
import Orders from './screens/Orders'
import OrderDetail from './screens/OrderDetail'
import Money from './screens/Money'
import AgreementDetail from './screens/AgreementDetail'
import TermsDetail from './screens/TermsDetail'
import SupplierHome from './screens/SupplierHome'
import History from './screens/History'
import Documents from './screens/Documents'
import Alerts from './screens/Alerts'
import Market from './screens/Market'
import MarketSupplier from './screens/MarketSupplier'
import Dealers from './screens/Dealers'
import DealerAccount from './screens/DealerAccount'
import SupplierPage from './screens/SupplierPage'
import SupplierPayments from './screens/SupplierPayments'
import SupplierSales from './screens/SupplierSales'
import SupplierReviews from './screens/SupplierReviews'
import Admin from './screens/Admin'
import Statement from './screens/Statement'

export default function App() {
  const [user, setUser] = useState<User | null>(session.user)
  const route = useRoute()

  useEffect(() => {
    const ended = () => setUser(null)
    window.addEventListener(SESSION_ENDED, ended)
    return () => window.removeEventListener(SESSION_ENDED, ended)
  }, [])

  // A dealer statement is shared as a link and opens for anyone who has it, logged in or not.
  if (route.parts[0] === 'statement' && route.parts[1]) return <Statement token={route.parts[1]} />
  if (!user || !session.token()) return <Login onDone={setUser} />
  return <SignedIn user={user} onLogout={() => { session.clear(); setUser(null) }} />
}

function SignedIn({ user, onLogout }: { user: User; onLogout: () => void }) {
  const route = useRoute()
  const projects = useLoad(api.projects, `projects-${user.id}`)
  // Refreshed on every move so the bell's count stays current.
  const home = useLoad(api.home, `home-${user.id}-${route.parts.join('/')}`)
  const list = projects.data ?? []
  const projectId = route.parts[0] === 'p' ? Number(route.parts[1]) : undefined
  const isSupplier = list.some((p) => p.myRole === 'SUPPLIER') || !!home.data?.supplier
  const sites = list.filter((p) => p.myRole !== 'SUPPLIER')
  const shell: Shell = {
    user, sites, projectId, role: list.find((p) => p.id === projectId)?.myRole, isSupplier,
    home: home.data, reloadHome: home.reload, onLogout,
  }

  return (
    <ShellContext.Provider value={shell}>
      <div className="app">
        <Sidebar shell={shell} route={route} />
        <div className="col">
          <Screen route={route} user={user} projects={projects.data} home={home.data} error={projects.error ?? home.error}
            reloadProjects={() => { projects.reload(); home.reload() }} />
        </div>
      </div>
    </ShellContext.Provider>
  )
}

function Screen({ route, user, projects, home, error, reloadProjects }: {
  route: Route; user: User; projects: ProjectSummary[] | undefined; home: Home | undefined; error?: string; reloadProjects: () => void
}) {
  const { parts, query } = route
  if (!projects || !home) return <Loading error={error} />
  const sub = parts[1]
  if (parts[0] === 'supplier') {
    if (sub === 'page') return <SupplierPage onChanged={reloadProjects} />
    if (sub === 'payments') return <SupplierPayments query={query} />
    if (sub === 'sales') return <SupplierSales query={query} />
    if (sub === 'reviews') return <SupplierReviews />
    return <SupplierHome query={query} />
  }
  if (parts[0] === 'alerts') return <Alerts />
  if (parts[0] === 'market') return sub ? <MarketSupplier supplierId={Number(sub)} /> : <Market query={query} home={home} />
  if (parts[0] === 'dealers') return sub ? <DealerAccount supplierId={Number(sub)} home={home} /> : <Dealers />
  if (parts[0] === 'admin') return <Admin query={query} />
  if (parts[0] !== 'p') return <Sites projects={projects} home={home} onCreated={reloadProjects} />

  const projectId = Number(parts[1])
  const summary = projects.find((p) => p.id === projectId)
  if (!Number.isInteger(projectId) || !summary) return <Loading error="This site isn’t in your list." />
  const ctx = { projectId, role: summary.myRole, me: user.id }

  const [section, child] = [parts[2], parts[3] ? Number(parts[3]) : undefined]
  if (section === 'log') return <DailyLog {...ctx} query={query} />
  // A completed (handed over) site takes no new orders or trucks.
  const completed = summary.status === 'COMPLETED'
  // The owner or site lead fits the stage plan to the job until handover.
  const editPlan = managesSite(summary.myRole, summary.siteLead) && !completed
  if (section === 'stages') return child
    ? <StageDetail {...ctx} stageId={child} edit={editPlan} onChanged={reloadProjects} />
    : <Stages {...ctx} query={query} edit={editPlan} />
  if (section === 'orders') return child
    ? <OrderDetail {...ctx} orderId={child} completed={completed} />
    : <Orders {...ctx} query={query} completed={completed} />
  if (section === 'money') return <Money {...ctx} query={query} />
  if (section === 'docs') return <Documents {...ctx} query={query} />
  if (section === 'history') return <History {...ctx} query={query} />
  if (section === 'agreements' && child) return <AgreementDetail {...ctx} agreementId={child} />
  if (section === 'terms' && child) return <TermsDetail {...ctx} milestoneId={child} />
  return <Overview {...ctx} onChanged={reloadProjects} />
}

/** Laptop only: the logo, the bell, the site dropdown, the open site's pages, the person's other pages, then who is signed in. */
function Sidebar({ shell, route }: { shell: Shell; route: Route }) {
  const { sites, projectId, role, isSupplier, user, onLogout, home } = shell
  const top = route.parts[0]
  const section = top === 'p' ? (route.parts[2] ?? 'overview')
    : top === 'supplier' ? `supplier-${route.parts[1] ?? 'orders'}` : top ?? 'sites'
  const link = (key: string, href: string, icon: IconName, label: string, badge?: number) => (
    <a href={href} aria-current={section === key ? 'page' : undefined}><Icon name={icon} />{label}
      {badge ? <span className="badge" aria-label={`${badge} new`}>{badge}</span> : null}</a>
  )
  const base = `#/p/${projectId}`
  const buyer = sites.some((s) => s.myRole === 'OWNER' || s.myRole === 'CONTRACTOR')
  return (
    <aside className="sidebar" aria-label="CT">
      <a className="brand" href="#/"><Logo /><span><strong>Construction Tracker</strong><span>One record for the whole build</span></span></a>
      {sites.length > 0 && <label>Site<SiteSelect sites={sites} current={projectId} /></label>}
      <nav aria-label="Pages">
        {link('sites', '#/', 'sites', 'Home')}
        {link('alerts', '#/alerts', 'bell', 'Alerts', home?.unread)}
        {home?.market && link('market', '#/market', 'search', 'Find suppliers')}
        {buyer && link('dealers', '#/dealers', 'money', 'Dealer accounts')}
        {isSupplier && (
          <>
            <hr />
            {link('supplier-orders', '#/supplier', 'supply', 'Orders to supply')}
            {link('supplier-payments', '#/supplier/payments', 'money', 'Payments')}
            {link('supplier-page', '#/supplier/page', 'docs', 'My page and rates')}
            {link('supplier-sales', '#/supplier/sales', 'stages', 'Sales')}
            {link('supplier-reviews', '#/supplier/reviews', 'check', 'Reviews')}
          </>
        )}
        {home?.admin && link('admin', '#/admin', 'history', 'CT admin')}
        {projectId !== undefined && role && (
          <>
            <hr />
            {link('overview', base, 'overview', 'Overview')}
            {link('log', `${base}/log`, 'log', 'Daily log')}
            {link('stages', `${base}/stages`, 'stages', 'Stages')}
            {link('orders', `${base}/orders`, 'orders', 'Orders and stock')}
            {link('money', `${base}/money`, 'money', 'Money')}
            {link('docs', `${base}/docs`, 'docs', 'Documents')}
            {role === 'OWNER' && link('history', `${base}/history`, 'history', 'History')}
          </>
        )}
      </nav>
      <div className="foot">
        <span>{user.name ?? user.phone}</span>
        <button type="button" onClick={onLogout}>Log out</button>
      </div>
    </aside>
  )
}
