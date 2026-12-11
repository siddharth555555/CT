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
 * List filters live in the query after "?" (see filters.tsx).
 */
import { useEffect, useState } from 'react'
import { api, session, SESSION_ENDED, type ProjectSummary, type User } from './api'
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

export default function App() {
  const [user, setUser] = useState<User | null>(session.user)

  useEffect(() => {
    const ended = () => setUser(null)
    window.addEventListener(SESSION_ENDED, ended)
    return () => window.removeEventListener(SESSION_ENDED, ended)
  }, [])

  if (!user || !session.token()) return <Login onDone={setUser} />
  return <SignedIn user={user} onLogout={() => { session.clear(); setUser(null) }} />
}

function SignedIn({ user, onLogout }: { user: User; onLogout: () => void }) {
  const route = useRoute()
  const projects = useLoad(api.projects, `projects-${user.id}`)
  const list = projects.data ?? []
  const projectId = route.parts[0] === 'p' ? Number(route.parts[1]) : undefined
  const isSupplier = list.some((p) => p.myRole === 'SUPPLIER')
  const sites = list.filter((p) => p.myRole !== 'SUPPLIER')
  const shell: Shell = { user, sites, projectId, role: list.find((p) => p.id === projectId)?.myRole, isSupplier, onLogout }

  return (
    <ShellContext.Provider value={shell}>
      <div className="app">
        <Sidebar shell={shell} route={route} />
        <div className="col">
          <Screen route={route} user={user} projects={projects.data} error={projects.error} reloadProjects={projects.reload} />
        </div>
      </div>
    </ShellContext.Provider>
  )
}

function Screen({ route, user, projects, error, reloadProjects }: {
  route: Route; user: User; projects: ProjectSummary[] | undefined; error?: string; reloadProjects: () => void
}) {
  const { parts, query } = route
  if (!projects) return <Loading error={error} />
  if (parts[0] === 'supplier') return <SupplierHome query={query} />
  if (parts[0] !== 'p') return <Sites projects={projects} onCreated={reloadProjects} />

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

/** Laptop only: the logo, the site dropdown, the open site's pages, then who is signed in. */
function Sidebar({ shell, route }: { shell: Shell; route: Route }) {
  const { sites, projectId, role, isSupplier, user, onLogout } = shell
  const section = route.parts[0] === 'p' ? (route.parts[2] ?? 'overview') : route.parts[0] === 'supplier' ? 'supplier' : 'sites'
  const link = (key: string, href: string, icon: IconName, label: string) => (
    <a href={href} aria-current={section === key ? 'page' : undefined}><Icon name={icon} />{label}</a>
  )
  const base = `#/p/${projectId}`
  return (
    <aside className="sidebar" aria-label="CT">
      <a className="brand" href="#/"><Logo /><span><strong>Construction Tracker</strong><span>One record for the whole build</span></span></a>
      {sites.length > 0 && <label>Site<SiteSelect sites={sites} current={projectId} /></label>}
      <nav aria-label="Pages">
        {link('sites', '#/', 'sites', 'All sites')}
        {isSupplier && link('supplier', '#/supplier', 'supply', 'Orders to supply')}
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
