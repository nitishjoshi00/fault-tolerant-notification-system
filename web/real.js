/* The real service. RealKitchen has the same shape as Kitchen, so the devices can't tell them apart. */
(() => {
  const AT = { PENDING: 'rail', PROCESSING: 'oven', RETRYING: 'hook', SENT: 'gone', DLQ: 'tray' };
  const call = async (method, path, body, headers = {}) => {
    const r = await fetch(path, { method, headers: { ...(body && { 'Content-Type': 'application/json' }), ...headers }, body: body && JSON.stringify(body) });
    const text = await r.text(); let data = null; try { data = text ? JSON.parse(text) : null; } catch { /* not JSON: a proxy or a plain web server answered */ }
    if (!r.ok) throw Object.assign(new Error((data && data.detail) || 'The service answered ' + r.status + '. Try again in a minute.'), { status: r.status }); return data;
  };

  class RealKitchen {
    constructor(service) { this.service = service; this.orders = []; this.events = []; this.now = 0; this.tokens = {}; this.ovens = Object.fromEntries(['EMAIL', 'SMS', 'PUSH'].map(c => [c, { up: true }])); this.busy = false; this.wait = 0; }
    drain() { const e = this.events; this.events = []; return e; }

    /* proof that an address is yours */
    ready(channel, to) { return channel === 'PUSH' ? !!this.subscription : !this.service.codeNeeded || (this.tokens[channel] || {}).to === to.toLowerCase(); }
    askCode(channel, to) { return call('POST', 'verifications', { channel, recipient: to }); }
    async confirm(channel, to, code) { const { token } = await call('POST', 'verifications/confirm', { channel, recipient: to, code }); this.tokens[channel] = { to: to.toLowerCase(), token }; }
    /** Asks the browser for permission. The address it gives back works for this browser only. */
    async allowPush() {
      if (!this.service.pushKey) throw new Error('Push is not set up on this server yet.');
      if (!('serviceWorker' in navigator) || !('PushManager' in window)) throw new Error('This browser can\'t receive push. On an iPhone, add this page to the Home Screen first.');
      if (await Notification.requestPermission() !== 'granted') throw new Error('You said no to notifications. You can change that in the browser\'s settings.');
      const worker = await navigator.serviceWorker.register('sw.js'); await navigator.serviceWorker.ready;
      const raw = atob(this.service.pushKey.replace(/-/g, '+').replace(/_/g, '/')), key = Uint8Array.from(raw, c => c.charCodeAt(0));
      this.subscription = JSON.stringify(await worker.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: key }));
    }

    async send({ channel, to, text }) {
      const n = await call('POST', 'notifications', { channel, recipient: channel === 'PUSH' ? this.subscription : to, subject: 'Test from Nitish\'s kitchen', content: text }, { 'Idempotency-Key': crypto.randomUUID(), ...(this.tokens[channel] && { 'X-Recipient-Token': this.tokens[channel].token }) });
      const o = { id: n.id, channel, to, text, status: 'PENDING', at: 'spike', fails: 0, created: this.now, since: this.now }; this.orders.push(o); return o;
    }
    tick(ms) { this.now += ms; this.wait -= ms; if (this.wait <= 0 && !this.busy) { this.wait = 500; this.look(); } }
    async look() { // follows only our own messages, by their ids
      const open = this.orders.filter(o => o.at !== 'gone').slice(-30); if (!open.length) return; this.busy = true;
      try {
        for (const n of await call('GET', 'notifications?ids=' + open.map(o => o.id).join())) {
          const o = open.find(q => q.id === n.id); if (o.status !== n.status) o.since = this.now;
          Object.assign(o, { status: n.status, at: AT[n.status], fails: n.retryCount, next: this.now + 1000 * 2 ** n.retryCount - (Date.now() - Date.parse(n.updatedAt)), problem: n.lastError });
          if (n.status === 'SENT') this.events.push({ type: 'sent', order: o });
        }
      } catch (e) { console.info('No answer from the service.', e.message); this.wait = 2000; }
      this.busy = false;
    }
  }
  /** Null when this page has no service behind it, for example in a preview. */
  const findService = async () => { try { const s = await call('GET', 'service'); return s && s.real ? s : null; } catch { return null; } };
  Object.assign(window.Pizza = window.Pizza || {}, { RealKitchen, findService, call });
})();
