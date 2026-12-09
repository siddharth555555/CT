/**
 * App shell: login gate, the sites sidebar (desktop) and hash routes.
 *   #/                         your sites
 *   #/supplier                 supplier's own orders across sites
 *   #/p/:id                    project overview          #/p/:id/stages[/:stageId]
 *   #/p/:id/orders[/:orderId]  orders and stock          #/p/:id/money
 */
import { useEffect, useState } from 'react'
import { api, session, SESSION_ENDED, type ProjectSummary, type User } from './api'
import { useLoad, useRoute } from './hooks'
import { Loading } from './ui'
import Login from './screens/Login'
import Sites from './screens/Sites'
import Overview from './screens/Overview'
import Stages from './screens/Stages'
import StageDetail from './screens/StageDetail'
import Orders from './screens/Orders'
import OrderDetail from './screens/OrderDetail'
import Money from './screens/Money'
import SupplierHome from './screens/SupplierHome'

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
  const projectId = route[0] === 'p' ? Number(route[1]) : undefined
  const isSupplier = list.some((p) => p.myRole === 'SUPPLIER')

  return (
    <div className="app">
      <Sidebar projects={list} current={projectId} supplierView={route[0] === 'supplier'} isSupplier={isSupplier} user={user} onLogout={onLogout} />
      <Screen route={route} user={user} projects={projects.data} error={projects.error} reloadProjects={projects.reload} />
    </div>
  )
}

function Screen({ route, user, projects, error, reloadProjects }: {
  route: string[]; user: User; projects: ProjectSummary[] | undefined; error?: string; reloadProjects: () => void
}) {
  if (!projects) return <Loading error={error} />
  if (route[0] === 'supplier') return <SupplierHome />
  if (route[0] !== 'p') return <Sites projects={projects} onCreated={reloadProjects} />

  const projectId = Number(route[1])
  const summary = projects.find((p) => p.id === projectId)
  if (!Number.isInteger(projectId) || !summary) return <Loading error="This site isn’t in your list." />
  const ctx = { projectId, role: summary.myRole, me: user.id }

  const [section, child] = [route[2], route[3] ? Number(route[3]) : undefined]
  if (section === 'stages') return child ? <StageDetail {...ctx} stageId={child} /> : <Stages {...ctx} />
  if (section === 'orders') return child ? <OrderDetail {...ctx} orderId={child} /> : <Orders {...ctx} />
  if (section === 'money') return <Money {...ctx} />
  return <Overview {...ctx} onChanged={reloadProjects} />
}

function Sidebar({ projects, current, supplierView, isSupplier, user, onLogout }: {
  projects: ProjectSummary[]; current?: number; supplierView: boolean; isSupplier: boolean; user: User; onLogout: () => void
}) {
  const sites = projects.filter((p) => p.myRole !== 'SUPPLIER')
  return (
    <nav className="sidebar" aria-label="Sites">
      <a className="brand" href="#/" style={{ padding: 0 }}>CT</a>
      <ul>
        {sites.map((p) => (
          <li key={p.id}>
            <a href={`#/p/${p.id}`} aria-current={p.id === current ? 'page' : undefined}>
              {p.name}<span className="sub">{p.status === 'PLANNING' ? 'Planning' : p.status === 'ACTIVE' ? 'Work going on' : p.status === 'ON_HOLD' ? 'On hold' : 'Completed'}</span>
            </a>
          </li>
        ))}
        {isSupplier && (
          <li><a href="#/supplier" aria-current={supplierView ? 'page' : undefined}>Orders to supply<span className="sub">Your supplier view</span></a></li>
        )}
      </ul>
      <div className="foot">
        <span className="muted" style={{ color: '#A9AEAB' }}>{user.name ?? user.phone}</span>
        <button type="button" onClick={onLogout}>Log out</button>
      </div>
    </nav>
  )
}
