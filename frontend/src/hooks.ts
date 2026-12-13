/** Small shared hooks: hash routing, loading data, and running an action with its error. */
import { createContext, useCallback, useContext, useEffect, useState } from 'react'
import { ApiError, type Home, type Page, type ProjectSummary, type Role, type User } from './api'

export interface Route {
  /** "#/p/3/orders/14?q=x" → ["p", "3", "orders", "14"] */
  parts: string[]
  /** The part after "?": list filters live here, so Back and a shared link keep them. */
  query: URLSearchParams
}

const ROUTE_EVENT = 'ct:route'

function readRoute(): Route {
  const [path, search = ''] = window.location.hash.replace(/^#\/?/, '').split('?')
  return { parts: path.split('/').filter(Boolean), query: new URLSearchParams(search) }
}

/** Current route from the URL hash. Navigating scrolls to the top; changing only filters doesn't. */
export function useRoute(): Route {
  const [route, setRoute] = useState(readRoute)
  useEffect(() => {
    const onNavigate = () => {
      setRoute(readRoute())
      window.scrollTo(0, 0)
    }
    const onFilter = () => setRoute(readRoute())
    window.addEventListener('hashchange', onNavigate)
    window.addEventListener(ROUTE_EVENT, onFilter)
    return () => {
      window.removeEventListener('hashchange', onNavigate)
      window.removeEventListener(ROUTE_EVENT, onFilter)
    }
  }, [])
  return route
}

export function go(path: string) {
  window.location.hash = path
}

/**
 * Changes query values on the current route (undefined or "" removes one) without a history entry
 * per keystroke or a jump to the top.
 */
export function setQuery(patch: Record<string, string | undefined>) {
  const { parts, query } = readRoute()
  for (const [key, value] of Object.entries(patch)) {
    if (value === undefined || value === '') query.delete(key)
    else query.set(key, value)
  }
  const text = query.toString()
  window.history.replaceState(null, '', `#/${parts.join('/')}${text ? `?${text}` : ''}`)
  window.dispatchEvent(new Event(ROUTE_EVENT))
}

export interface Loaded<T> {
  data: T | undefined
  error: string | undefined
  reload: () => void
}

/**
 * Loads data with `load` and reloads when `key` changes. Keeps the last data on screen while
 * reloading, so an action's refresh doesn't flash the page.
 */
export function useLoad<T>(load: () => Promise<T>, key: string): Loaded<T> {
  const [data, setData] = useState<T>()
  const [error, setError] = useState<string>()
  const [tick, setTick] = useState(0)

  useEffect(() => {
    let live = true
    load().then(
      (d) => { if (live) { setData(d); setError(undefined) } },
      (e: unknown) => { if (live) setError(messageOf(e)) },
    )
    return () => { live = false }
    // `load` is a new function each render; `key` says when the data it fetches changes.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, tick])

  return { data, error, reload: useCallback(() => setTick((t) => t + 1), []) }
}

/** Runs one action at a time; exposes busy and the error message to show next to the button. */
export function useAction() {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()

  const run = useCallback(async (action: () => Promise<unknown>, after?: () => void) => {
    setBusy(true)
    setError(undefined)
    try {
      await action()
      after?.()
    } catch (e) {
      setError(messageOf(e))
    } finally {
      setBusy(false)
    }
  }, [])

  return { busy, error, run }
}

export function messageOf(e: unknown): string {
  return e instanceof ApiError || e instanceof Error ? e.message : 'Something went wrong. Try again.'
}

export interface Paged<T> {
  items: T[]
  total: number
  sum: number | null
  error: string | undefined
  loading: boolean
  /** Loads the next page and appends it. */
  loadMore: () => void
  reload: () => void
}

/**
 * A server-filtered list loaded page by page. A new `key` (the filters) starts again from page 0;
 * `loadMore` appends the next page.
 */
export function usePaged<T>(load: (page: number) => Promise<Page<T>>, key: string): Paged<T> {
  const [state, setState] = useState<{ key: string; items: T[]; total: number; sum: number | null; page: number }>()
  const [error, setError] = useState<string>()
  const [loading, setLoading] = useState(false)
  const [tick, setTick] = useState(0)

  // Only "Show more" marks loading itself; a first load is "loading" because nothing is there yet.
  const fetchPage = useCallback((page: number, append: boolean) => {
    load(page).then(
      (res) => {
        setState((prev) => ({
          key, page, total: res.total, sum: res.sum,
          items: append && prev?.key === key ? [...prev.items, ...res.items] : res.items,
        }))
        setError(undefined)
      },
      (e: unknown) => setError(messageOf(e)),
    ).finally(() => setLoading(false))
    // `load` changes every render; `key` names what it loads.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key])

  useEffect(() => { fetchPage(0, false) }, [fetchPage, tick])

  const current = state?.key === key ? state : undefined
  return {
    items: current?.items ?? [],
    total: current?.total ?? 0,
    sum: current?.sum ?? null,
    error,
    loading: loading || !current,
    loadMore: () => {
      if (!current) return
      setLoading(true)
      fetchPage(current.page + 1, true)
    },
    reload: useCallback(() => setTick((t) => t + 1), []),
  }
}

/** The phone's position, or undefined if it isn't shared within a few seconds (saving never waits on it). */
export function here(): Promise<{ latitude: number; longitude: number } | undefined> {
  if (!('geolocation' in navigator)) return Promise.resolve(undefined)
  return new Promise((resolve) => {
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ latitude: Number(p.coords.latitude.toFixed(6)), longitude: Number(p.coords.longitude.toFixed(6)) }),
      () => resolve(undefined),
      { enableHighAccuracy: true, timeout: 8000, maximumAge: 60000 })
  })
}

/** What every screen knows about where it is: who is signed in, their sites, the open site and their role on it. */
export interface Shell {
  user: User
  sites: ProjectSummary[]
  projectId?: number
  role?: Role
  isSupplier: boolean
  /** From /me/home: may browse the market, is a CT admin, unread alerts, their supplier page if they have one. */
  home?: Home
  reloadHome: () => void
  onLogout: () => void
}

export const ShellContext = createContext<Shell | null>(null)
export const useShell = () => useContext(ShellContext)
