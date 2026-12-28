/* The real thing: same methods as Kitchen, answered by the Java service.
   Used when index.html has <meta name="api" content="https://...">. */
(() => {
  const { Kitchen, CHANNELS } = window.Pizza;
  window.Pizza.HttpKitchen = class extends Kitchen {
    constructor(base, adminKey) { super(); this.simulated = false; this.base = base.replace(/\/$/, ''); this.adminKey = adminKey; this.poll(); }
    async call(method, path, body, headers = {}) {
      const r = await fetch(this.base + path, { method, headers: { ...(body && { 'Content-Type': 'application/json' }), ...headers }, body: body && JSON.stringify(body) });
      const text = await r.text(), data = text ? JSON.parse(text) : null; if (!r.ok) throw new Error((data && data.detail) || 'The kitchen answered ' + r.status); return data;
    }
    admin(method, path, body) { return this.call(method, '/admin' + path, body, { 'X-Admin-Key': this.adminKey || '' }); }
    async send({ channel, to, text, key }) { return this.read(await this.call('POST', '/notifications', { channel, recipient: to, content: text }, key ? { 'Idempotency-Key': key } : {})); }
    flip(channel, up) { return this.admin('PUT', '/channels/' + channel, { up }); }
    async putBack(channel) { let n = 0; for (const c of channel ? [channel] : CHANNELS) n += (await this.admin('POST', `/channels/${c}/requeue`)).requeued; return n; }
    chefLeaves() { /* can't be done from outside: stop one copy of the service instead */ }
    tick(ms) { this.now += ms; }
    read(n) {
      let o = this.orders.find(q => q.id === n.id); if (!o) this.orders.push(o = { id: n.id, channel: n.channel, tries: [], created: this.now });
      if (o.status !== n.status) o.since = this.now;
      Object.assign(o, { to: n.recipient, status: n.status, fails: n.retryCount, at: { PENDING: 'rail', PROCESSING: 'oven', RETRYING: 'hook', SENT: 'gone', DLQ: 'tray' }[n.status], next: Date.parse(n.updatedAt) - Date.now() + this.now + 1000 * 2 ** n.retryCount });
      if (n.attempts && n.attempts.length) o.tries = n.attempts.map(a => ({ t: this.now - (Date.now() - Date.parse(a.at)), what: a.outcome === 'SENT' ? 'Sent' : a.error, ok: a.outcome === 'SENT' }));
      return o;
    }
    async poll() {
      try { const b = await this.call('GET', '/board'); b.newest.reverse().forEach(n => this.read(n)); for (const c of b.channels) { const v = this.ovens[c.channel]; if (v.up !== c.up) { v.up = c.up; v.changed = this.now; } v.breaker.state = c.breaker; } } catch (e) { console.info('The kitchen is not answering.', e.message); }
      setTimeout(() => this.poll(), document.hidden ? 5000 : 700);
    }
  };
})();
