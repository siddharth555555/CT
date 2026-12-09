/** Small shared hooks: hash routing, loading data, and running an action with its error. */
import { useCallback, useEffect, useState } from 'react'
import { ApiError } from './api'

/** Current route from the URL hash, e.g. "#/p/3/orders/14" → ["p", "3", "orders", "14"]. */
export function useRoute(): string[] {
  const read = () => window.location.hash.replace(/^#\/?/, '').split('/').filter(Boolean)
  const [parts, setParts] = useState(read)
  useEffect(() => {
    const onChange = () => {
      setParts(read())
      window.scrollTo(0, 0)
    }
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])
  return parts
}

export function go(path: string) {
  window.location.hash = path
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
