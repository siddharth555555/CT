/**
 * Browser alerts (web push). The backend gives its public key; the browser makes a subscription for this
 * device and the backend stores it. Nothing is asked until the person taps "Turn on phone alerts".
 */
import { api } from './api'

export type PushState = 'unsupported' | 'off' | 'on' | 'blocked' | 'not-set-up'

export function pushSupported(): boolean {
  return 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window
}

export async function pushState(): Promise<PushState> {
  if (!pushSupported()) return 'unsupported'
  if (Notification.permission === 'denied') return 'blocked'
  const reg = await navigator.serviceWorker.getRegistration()
  const sub = await reg?.pushManager.getSubscription()
  return sub ? 'on' : 'off'
}

/** Asks the browser for permission, subscribes this device and saves it on the server. */
export async function turnOnPush(): Promise<PushState> {
  if (!pushSupported()) return 'unsupported'
  const { key } = await api.pushKey()
  if (!key) return 'not-set-up'
  if (await Notification.requestPermission() !== 'granted') return 'blocked'
  const reg = await navigator.serviceWorker.register('/sw.js')
  await navigator.serviceWorker.ready
  const sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: fromBase64Url(key) })
  const json = sub.toJSON()
  await api.subscribePush({ endpoint: sub.endpoint, p256dh: json.keys?.p256dh ?? '', auth: json.keys?.auth ?? '' })
  return 'on'
}

function fromBase64Url(text: string): Uint8Array<ArrayBuffer> {
  const base64 = (text + '='.repeat((4 - (text.length % 4)) % 4)).replaceAll('-', '+').replaceAll('_', '/')
  const raw = atob(base64)
  const out = new Uint8Array(new ArrayBuffer(raw.length))
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i)
  return out
}
