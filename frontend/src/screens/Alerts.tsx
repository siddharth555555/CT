/**
 * The bell: what happened for you (new orders, payments to confirm, a late truck...), newest first, and
 * the switch for phone alerts. Opening one marks it read and goes to its page.
 */
import { useEffect, useState } from 'react'
import { api, type Notification, type Page as PageOf } from '../api'
import { go, useAction, useLoad, useShell } from '../hooks'
import { dayTime } from '../format'
import { ErrorText, Loading, Page } from '../ui'
import { pushState, turnOnPush, type PushState } from '../push'

export default function Alerts() {
  const shell = useShell()
  const [pages, setPages] = useState(1)
  const { data, error, reload } = useLoad(async () => {
    const all: PageOf<Notification>[] = []
    for (let i = 0; i < pages; i++) all.push(await api.notifications(i))
    return { items: all.flatMap((p) => p.items), total: all[0]?.total ?? 0 }
  }, `alerts-${pages}`)
  const action = useAction()

  if (!data) return <Loading error={error} />
  const open = (n: Notification) => void action.run(async () => {
    if (!n.read) await api.readNotification(n.id)
    shell?.reloadHome()
    if (n.link) go(n.link.replace(/^#/, ''))
    else reload()
  })

  return (
    <Page title="Alerts" sub={data.total ? `${data.total} in all.` : undefined}
      actions={<button type="button" className="btn secondary" disabled={action.busy}
        onClick={() => void action.run(async () => { await api.readAllNotifications(); shell?.reloadHome() }, reload)}>Mark all read</button>}>
      <PushSwitch />
      <ErrorText error={action.error} />
      {data.items.length === 0 ? <p className="muted">Nothing yet. New orders, payments and late deliveries show up here.</p> : (
        <ul className="list">
          {data.items.map((n) => (
            <li key={n.id} className={n.read ? undefined : 'unread'}>
              <button type="button" className="item" onClick={() => open(n)}>
                <span>
                  <strong>{n.title}</strong>
                  <span className="small muted">{dayTime(n.at)}{n.read ? '' : '. New'}</span>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
      {data.items.length < data.total && <button type="button" className="btn secondary" onClick={() => setPages(pages + 1)}>Show more</button>}
    </Page>
  )
}

const pushText: Record<PushState, string> = {
  unsupported: 'This browser can’t show phone alerts. You’ll still see them here.',
  off: 'Get a phone alert when something needs you, even with CT closed.',
  on: 'Phone alerts are on for this device.',
  blocked: 'Alerts are blocked for CT in this browser. Allow them in the browser’s site settings, then try again.',
  'not-set-up': 'Phone alerts aren’t set up on this server yet. You’ll still see everything here.',
}

/** "Turn on phone alerts": asks the browser only when tapped. */
function PushSwitch() {
  const [state, setState] = useState<PushState>()
  const action = useAction()
  useEffect(() => { void pushState().then(setState) }, [])
  if (!state) return null
  return (
    <section className="panel stack" aria-label="Phone alerts">
      <p className="small">{pushText[state]}</p>
      {state === 'off' && (
        <button type="button" className="btn" disabled={action.busy}
          onClick={() => void action.run(async () => setState(await turnOnPush()))}>Turn on phone alerts</button>
      )}
      <ErrorText error={action.error} />
    </section>
  )
}
