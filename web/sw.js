/* Runs in the background and shows a push message, also when the page is closed. */
self.addEventListener('push', e => {
  const m = e.data ? e.data.json() : {};
  e.waitUntil(self.registration.showNotification(m.title || 'A message for you', { body: m.body || '', tag: m.id, icon: 'icon-192.png' })); // same id, same tag: a copy replaces the first one
});
self.addEventListener('notificationclick', e => { e.notification.close(); e.waitUntil(self.clients.matchAll({ type: 'window' }).then(w => w.length ? w[0].focus() : self.clients.openWindow('./'))); });
