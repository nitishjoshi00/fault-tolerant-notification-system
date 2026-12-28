/* The rules of the kitchen, running in the browser. They copy the Java service one to one:
   DeliveryService (claim, send, write down), WithRetries (2 s, 4 s, 8 s), Breakers and NotificationService.
   RealKitchen in real.js looks the same from outside and talks to the real service. */
window.Pizza = window.Pizza || {};
(() => {
  const CHANNELS = ['EMAIL', 'SMS', 'PUSH'], WAITS = [2000, 4000, 8000], CLAIM = 10000, COOK = 950, RELAY = 550;

  class Breaker { // half of the last 20 calls failed (10 at least): stop calling for 5 seconds, then let 2 through
    constructor() { this.calls = []; this.state = 'CLOSED'; this.until = 0; this.trial = 0; }
    allows(now) {
      if (this.state === 'OPEN' && now >= this.until) { this.state = 'HALF_OPEN'; this.trial = 2; this.calls = []; }
      if (this.state === 'OPEN') return false;
      return this.state !== 'HALF_OPEN' || this.trial-- > 0;
    }
    record(ok, now) {
      this.calls.push(ok); if (this.calls.length > 20) this.calls.shift();
      if (this.calls.length < (this.state === 'HALF_OPEN' ? 2 : 10)) return;
      if (this.calls.filter(c => !c).length / this.calls.length >= .5) { this.state = 'OPEN'; this.until = now + 5000; }
      else if (this.state === 'HALF_OPEN') { this.state = 'CLOSED'; this.calls = []; }
    }
  }

  class Kitchen {
    constructor() { this.simulated = true; this.now = 0; this.speed = 1; this.count = 416; this.reset(); }
    reset() {
      this.orders = []; this.keys = new Map(); this.events = [];
      this.ovens = Object.fromEntries(CHANNELS.map(c => [c, { up: true, chef: true, back: 0, busy: null, breaker: new Breaker(), changed: -1e9 }]));
    }
    say(type, order, extra) { this.events.push({ type, order, ...extra }); }
    drain() { const e = this.events; this.events = []; return e; }

    /** POST /notifications */
    send({ channel, to, text, key }) {
      if (key && this.keys.has(key)) { const o = this.keys.get(key); o.repeats = (o.repeats || 0) + 1; this.say('repeat', o); return o; }
      const o = { id: this.count++, channel, to, text, status: 'PENDING', at: 'spike', tries: [], fails: 0, since: this.now, created: this.now };
      this.orders.push(o); if (key) this.keys.set(key, o); if (this.orders.length > 160) this.orders.splice(0, 40);
      this.say('taken', o); return o;
    }
    /** PUT /admin/channels/{channel} */
    flip(channel, up) { const v = this.ovens[channel]; if (v.up === up) return; v.up = up; v.changed = this.now; this.say(up ? 'lit' : 'died', null, { channel }); }
    /** POST /admin/channels/{channel}/requeue */
    putBack(channel) {
      const dead = this.orders.filter(o => o.status === 'DLQ' && (!channel || o.channel === channel));
      dead.forEach((o, i) => { Object.assign(o, { status: 'PENDING', at: 'spike', fails: 0, since: this.now + i * 70, back: (o.back || 0) + 1 }); o.tries.push({ t: this.now, what: 'Put back by the manager' }); });
      if (dead.length) this.say('requeued', null, { n: dead.length }); return dead.length;
    }
    /** What a crash looks like: the claim stays on the row until it runs out. */
    chefLeaves(channel) { const v = this.ovens[channel]; if (!v.chef) return; v.chef = false; v.back = this.now + 5000; const o = v.busy; if (o) { o.tries.push({ t: this.now, what: 'Chef walked out while sending' }); o.orphan = true; v.busy = null; } this.say('left', o, { channel }); }

    tick(ms) {
      this.now += ms * this.speed; const now = this.now;
      for (const o of this.orders) {
        if (o.at === 'spike' && now - o.since >= RELAY) { o.at = 'rail'; o.since = now; this.say('railed', o); }
        if (o.status === 'RETRYING' && now >= o.next && o.at === 'hook') { o.at = 'rail'; o.first = true; }
        if (o.orphan && now >= o.claimUntil) { o.orphan = false; o.status = 'RETRYING'; o.at = 'rail'; o.first = true; o.tries.push({ t: now, what: 'Claim ran out, next chef takes it' }); }
      }
      for (const c of CHANNELS) {
        const v = this.ovens[c]; if (!v.chef && now >= v.back) { v.chef = true; this.say('returned', null, { channel: c }); }
        if (v.busy) { if (now - v.busy.since >= COOK) this.finish(v, v.busy); continue; }
        if (!v.chef) continue;
        const rail = this.orders.filter(o => o.channel === c && o.at === 'rail'), o = rail.find(q => q.first) || rail[0]; if (!o) continue;
        Object.assign(o, { status: 'PROCESSING', at: 'oven', since: now, claimUntil: now + CLAIM, first: false }); v.busy = o; this.say('claimed', o);
      }
    }
    finish(v, o) {
      v.busy = null; const now = this.now; let error = null, never = false;
      if (!v.breaker.allows(now)) error = 'Failed too often, not calling it';
      else if (o.wrong) { error = 'No such number'; never = true; }
      else { if (!v.up) error = 'No answer from the provider'; v.breaker.record(!error, now); }
      if (!error) { Object.assign(o, { status: 'SENT', at: 'gone', since: now }); o.tries.push({ t: now, what: 'Sent', ok: true }); this.say('sent', o); return; }
      o.fails++; o.tries.push({ t: now, what: error }); o.since = now;
      if (never || o.fails >= 4) { o.status = 'DLQ'; o.at = 'tray'; this.say('dead', o); }
      else { o.status = 'RETRYING'; o.at = 'hook'; o.wait = WAITS[o.fails - 1]; o.next = now + o.wait; this.say('retry', o); }
    }
    counts() { const n = { taken: this.orders.length, sent: 0, tray: 0, moving: 0 }; for (const o of this.orders) o.status === 'SENT' ? n.sent++ : o.status === 'DLQ' ? n.tray++ : n.moving++; return n; }
  }

  /** The same checks as RecipientRules. */
  const problem = (channel, to) => {
    if (channel === 'EMAIL') return to.length <= 254 && /^[^\s@<>,;]{1,64}@[^\s@<>,;]+\.[^\s@<>,;.]{2,}$/.test(to) ? null : 'That doesn\'t look like an email address.';
    if (channel === 'SMS') return /^\+3538\d{8}$/.test(to) ? null : 'Use an Irish mobile number like +353871234567.';
    return null;
  };
  Object.assign(window.Pizza, { Kitchen, CHANNELS, problem });
})();
