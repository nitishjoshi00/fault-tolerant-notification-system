/* The rules of the notification service, running in the browser.
   They copy the Java code: NotificationService (accept), OutboxRelay, RateLimiter (Redis), DeliveryService (claim,
   send, write down), Breakers and WithRetries (2 s, 4 s, 8 s). Nothing on this page sends a real message through it.
   RealService in real.js looks the same from outside and talks to the real thing. */
window.Gate = window.Gate || {};
(() => {
  const CHANNELS = ['EMAIL', 'SMS', 'PUSH'];
  const RATE = { EMAIL: [5, 10], SMS: [1, 5], PUSH: [20, 40] };  // sends per second, burst
  const TAKES = { EMAIL: 420, SMS: 620, PUSH: 260 };             // how long a provider needs to answer
  const WAITS = [2000, 4000, 8000], CLAIM = 13000, RELAY = 200, CONSUMERS = 3;
  const RESTART = 6000;                                          // sped up: Kafka really waits 45 s for a dead consumer

  /** Half of the last 20 calls failed (10 at least): stop calling for 5 seconds, then let 2 through. */
  class Breaker {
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

  /** token-bucket.lua: an empty bucket still gives out a place in the line, so nobody can push in. */
  class Bucket {
    constructor([rate, burst]) { this.rate = rate; this.burst = this.tokens = burst; this.at = 0; }
    take(now) { this.tokens = Math.min(this.burst, this.tokens + (now - this.at) * this.rate / 1000) - 1; this.at = now; return this.tokens >= 0 ? 0 : -this.tokens * 1000 / this.rate; }
  }

  class Service {
    constructor() { this.simulated = true; this.now = 0; this.count = 1; this.reset(); }
    reset() {
      this.messages = []; this.keys = new Map(); this.events = []; this.kafka = true; this.server = true; this.back = 0; this.relayAt = 0;
      this.channels = Object.fromEntries(CHANNELS.map(c => [c, { up: true, breaker: new Breaker(), bucket: new Bucket(RATE[c]), busy: [] }]));
    }
    say(type, m, more) { this.events.push({ type, m, ...more }); }
    drain() { const e = this.events; this.events = []; return e; }

    /** POST /notifications. The row and its outbox ticket are saved together, then the caller hears yes. */
    send({ channel, to, text, key, seat = null, never = false }) {
      if (key && this.keys.has(key)) {
        const first = this.keys.get(key);
        if (first.text !== text || first.to !== to) throw Object.assign(new Error('Same key, different message'), { status: 422 });
        first.repeats = (first.repeats || 0) + 1; this.say('repeat', first); return first;
      }
      const m = { id: this.count++, channel, to, text, seat, never, status: 'PENDING', at: 'outbox', fails: 0, tries: [], created: this.now, since: this.now };
      this.messages.push(m); if (key) this.keys.set(key, m);
      if (this.messages.length > 900) this.messages.splice(0, 200);
      this.say('saved', m); return m;
    }
    /** PUT /admin/channels/{channel} */
    flip(channel, up) { const c = this.channels[channel]; if (c.up === up) return; c.up = up; this.say(up ? 'up' : 'down', null, { channel }); }
    /** docker kill kafka, and docker start kafka */
    flipKafka(up) { if (this.kafka === up) return; this.kafka = up; this.say(up ? 'kafka-up' : 'kafka-down'); }
    /** docker kill app. Whatever a consumer had claimed stays claimed until the claim runs out. */
    pull() {
      if (!this.server) return; this.server = false; this.back = this.now + RESTART;
      for (const c of CHANNELS) { for (const m of this.channels[c].busy) { if (m.at === 'sending') { m.at = 'orphan'; m.tries.push({ t: this.now, what: 'The server died while sending' }); } else m.at = 'topic'; } this.channels[c].busy = []; }
      this.say('crash');
    }
    /** POST /admin/channels/{channel}/requeue */
    putBack(channel) {
      const dead = this.messages.filter(m => m.status === 'DLQ' && !m.never && (!channel || m.channel === channel));
      for (const m of dead) { Object.assign(m, { status: 'PENDING', at: 'outbox', fails: 0, since: this.now, requeued: true }); m.tries.push({ t: this.now, what: 'Put back by hand' }); this.say('requeued', m); }
      return dead.length;
    }

    tick(ms) { for (let left = ms; left > 0; left -= 50) this.step(Math.min(50, left)); }
    step(ms) {
      const now = this.now += ms;
      if (!this.server) { if (now < this.back) return; this.server = true; this.say('restart'); }
      if (this.kafka && now >= this.relayAt) { // OutboxRelay: 100 at a time
        this.relayAt = now + RELAY; let n = 0;
        for (const m of this.messages) if (m.at === 'outbox' && now - m.since >= RELAY && n++ < 100) { m.at = 'topic'; m.since = now; this.say('published', m); }
      }
      for (const m of this.messages) {
        if (m.at === 'retry' && now >= m.next && this.kafka) { m.at = 'topic'; m.since = now; this.say('again', m); }
        if (m.at === 'orphan' && now >= m.claimUntil) { m.at = 'topic'; m.status = 'RETRYING'; m.since = now; m.tries.push({ t: now, what: 'The claim ran out, another consumer takes it' }); this.say('again', m); }
      }
      for (const c of CHANNELS) {
        const s = this.channels[c];
        for (const m of [...s.busy]) {
          if (m.at === 'slot' && now >= m.slot) { Object.assign(m, { at: 'sending', status: 'PROCESSING', since: now, claimUntil: now + CLAIM, ends: now + this.answer(s, m, now) }); this.say('claimed', m); }
          else if (m.at === 'sending' && now >= m.ends) { s.busy.splice(s.busy.indexOf(m), 1); this.finish(s, m); }
        }
        if (!this.kafka || s.busy.length >= CONSUMERS) continue;
        for (const m of this.messages) if (m.channel === c && m.at === 'topic') { m.at = 'slot'; m.since = now; m.slot = now + s.bucket.take(now); s.busy.push(m); this.say('taken', m); if (s.busy.length >= CONSUMERS) break; }
      }
    }
    /** Decides what the provider will say, and returns how long that takes. */
    answer(s, m, now) {
      m.error = null; m.final = false;
      if (!s.breaker.allows(now)) { m.error = 'Not called, it failed too often just now'; return 60; }
      if (m.never) { m.error = 'This number does not exist'; m.final = true; return TAKES[m.channel]; }
      m.called = true; return s.up ? TAKES[m.channel] * (.7 + Math.random() * .6) : 900;
    }
    finish(s, m) {
      const now = this.now; if (m.called && !m.final && !m.error) { if (!s.up) m.error = 'No answer from the provider'; s.breaker.record(!m.error, now); } m.called = false; m.since = now;
      if (!m.error) { m.status = 'SENT'; m.at = 'done'; m.tries.push({ t: now, what: 'Sent', ok: true }); this.say('sent', m); return; }
      m.fails++; m.tries.push({ t: now, what: m.error });
      if (m.final || m.fails > WAITS.length) { m.status = 'DLQ'; m.at = 'dlq'; this.say('dead', m); return; }
      m.status = 'RETRYING'; m.at = 'retry'; m.wait = WAITS[m.fails - 1]; m.next = now + m.wait; this.say('failed', m);
    }
    get idle() { return this.server && !this.messages.some(m => m.at !== 'done' && m.at !== 'dlq'); }
  }

  /* The same checks as RecipientRules and SmsText. */
  const PLAIN = '@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !"#¤%&\'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà', DOUBLE = '^{}\\[~]|€';
  const problem = (channel, to, text = '') => {
    if (channel === 'EMAIL') return to.length <= 254 && /^[^\s@<>,;]{1,64}@[^\s@<>,;]+\.[^\s@<>,;.]{2,}$/.test(to) ? null : 'That doesn\'t look like an email address.';
    if (channel === 'SMS') {
      if (!/^\+3538\d{8}$/.test(to)) return 'Use an Irish mobile number like +353871234567.';
      const odd = [...text].some(c => !PLAIN.includes(c) && !DOUBLE.includes(c)), n = odd ? text.length : [...text].reduce((a, c) => a + (DOUBLE.includes(c) ? 2 : 1), 0);
      if (n > (odd ? 70 : 160)) return `One text has room for ${odd ? 70 : 160} characters${odd ? ' when it has an emoji or a special letter' : ''}, and this has ${n}.`;
    }
    return null;
  };
  Object.assign(window.Gate, { Service, CHANNELS, problem, RATE });
})();
