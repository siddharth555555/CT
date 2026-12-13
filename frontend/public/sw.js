/*
 * CT's service worker: only for alerts. A push carries no text (the server sends an empty push), so the
 * phone shows a plain "new update" note; tapping it opens the app on the alerts screen.
 */
self.addEventListener('push', (event) => {
  event.waitUntil(self.registration.showNotification('Construction Tracker', {
    body: 'You have a new update. Tap to see it.',
    icon: '/favicon.svg',
    tag: 'ct-update',
  }))
})

self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  event.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((list) => {
    const open = list.find((c) => 'focus' in c)
    if (open) {
      open.navigate('/#/alerts')
      return open.focus()
    }
    return self.clients.openWindow('/#/alerts')
  }))
})
