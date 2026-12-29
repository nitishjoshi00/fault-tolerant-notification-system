/* Accounts, receivers, drafts and messages to several people.
   SimAccounts keeps everything in this browser and copies the rules of the Java classes Receivers, Mailings and Drafts.
   RealAccounts has the same methods and calls the running service. mine.js can't tell them apart.
   Both write down each call, so that the page can show what the server does. */
(() => {
  const { Service, problem, call } = window.Gate, STOP = 50; // "Stop: " and a link take 50 characters of a text
  const NAME = /^[\p{L}\p{M}' -]{1,30}$/u, FACT = /(?:https?:\/\/|www\.)\S*[^\s.,;:!?)]|[^\s(]*\d(?:\S*[^\s.,;:!?)])?|\b(?:mon|tues|wednes|thurs|fri|satur|sun)day\b|\b(?:january|february|march|april|june|july|august|september|october|november|december)\b|\b(?:today|tomorrow|tonight|noon|midnight)\b/gi;
  const fail = (text, status = 400) => Object.assign(new Error(text), { status });
  /** What stands in the text and not in the wish: Drafts.added(). */
  const added = (wish, text) => { const facts = t => t.match(FACT) || [], said = new Set(facts(wish).map(f => f.toLowerCase())); return [...new Set(facts(text).filter(f => !said.has(f.toLowerCase())))]; };
  /** The stand-in for the AI: SimulatedDraftWriter. */
  const write = wish => {
    let t = wish.trim().replace(/^(please )?(tell|let|remind|inform|ask) (everyone|everybody|them|the \w+|all)( know)?( that| to)? /i, '') || wish.trim(); t = t[0].toUpperCase() + t.slice(1); if (!/[.!?]$/.test(t)) t += '.'; if (!/\d/.test(t)) t += ' Please answer by 18:00.';
    return { channel: /\b(now|today|tonight|urgent|cancelled|late|closed|minutes?)\b/i.test(wish) ? 'SMS' : wish.length > 120 ? 'EMAIL' : 'PUSH', text: t, added: added(wish, t) };
  };
  const GONE = ['nobody@example.com', '+353870000000'];

  class Book { // what both have in common: the list of calls
    constructor() { this.calls = []; this.wrote = () => {}; }
    note(method, path, status, text, code) { const c = { method, path, status, text, code }; this.calls.push(c); this.wrote(c); return c; }
    async told(method, path, code, job, text) { try { const r = await job(); this.note(method, path, r && r.status || 200, typeof text === 'function' ? text(r) : text, code); return r; } catch (e) { this.note(method, path, e.status || 503, e.message, code); throw e; } }
  }

  class SimAccounts extends Book {
    constructor() { super(); this.simulated = true; this.svc = new Service(); this.me = null; this.people = []; this.mailings = []; this.id = 1; this.keys = new Map(); this.drafts = 0; }
    login(name) { return this.told('POST', '/login/demo', 'cookie', async () => { name = name.trim(); if (!NAME.test(name)) throw fail('A name can have 30 letters, and no other signs.'); this.me = { name, demo: true }; return this.me; }, 'A demo account, and a cookie that no script can read. Redis remembers who it belongs to.'); }
    add({ name, channel, address }) {
      return this.told('POST', '/my/receivers', 'answer', async () => {
        name = name.trim(); address = channel === 'PUSH' ? null : (address || '').trim().toLowerCase().replace(channel === 'SMS' ? /\s/g : /^$/, ''); if (!NAME.test(name)) throw fail('A name can have 30 letters, and no other signs.');
        const known = address && this.people.find(p => p.channel === channel && p.address === address);
        if (known) { if (known.answer === 'NO') throw fail('They said no. Only they can change that, with the link they have.'); if (known.answer === 'BOUNCED') throw fail('Messages to this address came back, so nothing more is sent to it.'); known.again = known.removed; known.removed = false; return known; }
        const bad = channel !== 'PUSH' && problem(channel, address); if (bad) throw fail(bad); if (this.people.length >= 50) throw fail('One account can have 50 receivers.');
        const p = { id: 'r' + this.id++, name, channel, address, answer: 'INVITED', removed: false }; this.people.push(p); return p;
      }, p => p.again ? `${p.name} is back on the list, without a second question.` : p.channel === 'PUSH' ? `${p.name} is saved as INVITED. Push has no address yet, their own browser hands one over with the yes.` : `${p.name} is saved as INVITED, and one question goes out. Nothing else, until they say yes.`);
    }
    remove(p) { return this.told('DELETE', '/my/receivers/' + p.id, null, async () => { p.removed = true; return { status: 204 }; }, `${p.name} is off the list. The row stays, so adding them again can't send a second question.`); }
    answer(p, yes) { return this.told('POST', '/invitations/' + (p.invite || 'k3Vx') + (p.invite ? '' : '…'), yes ? 'answer' : 'yes', async () => { p.answer = yes ? 'YES' : 'NO'; return p; }, yes ? `${p.name} pressed yes. You can write to them now.` : `${p.name} said no. Even a message that is already waiting won't go to them.`); }
    draft(wish) { return this.told('POST', '/my/drafts', 'draft', async () => { if (!wish.trim()) throw fail('Say in a few words what they should know.'); if (++this.drafts > 20) throw fail('That\'s enough drafts for one day. You can still write it yourself.', 429); await new Promise(r => setTimeout(r, 650)); return write(wish); }, d => d.added.length ? `A draft came back. It has ${d.added.join(' and ')} in it, and you never said that.` : 'A draft came back, with nothing in it that you didn\'t say.'); }
    send({ people, text, key }) {
      return this.told('POST', '/my/messages', 'mailing', async () => {
        const same = this.keys.get(key); if (same) return Object.assign(same, { copy: true });
        if (!people.length) throw fail('Pick somebody who said yes.'); if (!text.trim()) throw fail('There is nothing to send yet.'); for (const p of people) if (p.answer !== 'YES' || p.removed) throw fail(p.name + ' hasn\'t said yes.');
        if (people.some(p => p.channel === 'SMS')) { const bad = problem('SMS', '+353870000001', text + 'x'.repeat(STOP)); if (bad) throw fail(bad.replace(/\.$/, '') + ', with the stop link.'); }
        const m = { id: 'm' + this.id++, text, status: 202, lines: people.map(p => ({ p, name: p.name, channel: p.channel, n: this.svc.send({ channel: p.channel, to: p.address || p.id, text, key: key + p.id, never: GONE.includes(p.address) }) })) }; this.mailings.unshift(m); this.keys.set(key, m); return m;
      }, m => m.copy ? 'The same key as before, so this is the first message again. Nobody gets it twice.' : `${m.lines.length} ${m.lines.length > 1 ? 'rows and ' + m.lines.length + ' tickets' : 'row and one ticket'}, saved in one transaction. 202 means "we have it".`);
    }
    retry(m) { return this.told('POST', `/my/messages/${m.id}/retry`, 'again', async () => { let n = 0; for (const l of m.lines) if (l.n.status === 'DLQ' && l.p.answer === 'YES') { Object.assign(l.n, { status: 'PENDING', at: 'outbox', fails: 0, since: this.svc.now }); n++; } return { again: n }; }, r => `${r.again} going round again. Everybody else is left alone.`); }
    async tick(ms) {
      this.svc.tick(ms);
      for (const e of this.svc.drain()) for (const m of this.mailings) for (const l of m.lines) if (l.n === e.m) {
        if (e.type === 'claimed' && l.p.answer !== 'YES') { l.n.never = true; l.stopped = true; }
        if (e.type === 'dead') { if (l.stopped) l.problem = 'They said stop'; else if (l.n.never) { l.problem = 'This address doesn\'t exist'; l.p.answer = 'BOUNCED'; } else l.problem = 'No answer, four times'; this.note('KAFKA', 'notifications.' + l.channel.toLowerCase() + '-dlq', 'DLQ', `${l.name}: ${l.problem.toLowerCase()}. It waits here with the reason.`, 'dead'); }
        if (e.type === 'failed' && l.n.fails === 1) this.note('KAFKA', 'notifications.' + l.channel.toLowerCase() + '-retry-0', 'RETRY', `The ${l.channel === 'SMS' ? 'text' : l.channel.toLowerCase()} company doesn't answer. ${l.name}'s message waits 2 seconds, then 4, then 8.`, 'retry');
        if (e.type === 'published' && m.lines[0] === l) this.note('KAFKA', 'notifications.*', 'SENT ON', 'The tickets went from the outbox to Kafka, one belt for each kind.', 'relay');
        if (e.type === 'sent') this.note('SQL', 'notifications', 'SENT', `${l.name} has it.`, 'claim');
      }
    }
    status(m) { return m.lines.map(l => ({ p: l.p, name: l.name, channel: l.channel, status: l.n.status, at: l.n.at, tries: l.n.fails, problem: l.n.status === 'DLQ' ? l.problem : null })); }
    cut(channel) { const up = !this.svc.channels[channel].up; this.svc.flip(channel, up); return up; }
    get busy() { return !this.svc.idle; }
  }

  /** The same, on the real server. Lines are fetched while something is on its way. */
  class RealAccounts extends Book {
    constructor(service) { super(); this.service = service; this.me = null; this.people = []; this.mailings = []; this.wait = 0; this.asking = false; }
    async take(p) { const old = this.people.find(q => q.id === p.id); if (old) return Object.assign(old, p, { removed: false }); p.removed = false; this.people.push(p); return p; }
    async resume() { try { this.me = await call('GET', 'my/account'); for (const p of await call('GET', 'my/receivers')) await this.take(p); await this.look(); return true; } catch { return false; } }
    login(name) { return this.told('POST', '/login/demo', 'cookie', async () => this.me = await call('POST', 'login/demo', { name: name.trim() }), 'A demo account, and a cookie that no script can read. Redis remembers who it belongs to.'); }
    askCode(email) { return this.told('POST', '/verifications', null, () => call('POST', 'verifications', { channel: 'EMAIL', recipient: email }), 'A six digit code is on its way to that inbox.'); }
    loginWithCode(email, code, name) { return this.told('POST', '/login', 'cookie', async () => this.me = await call('POST', 'login', { email, code, name }), 'The right code. A cookie that no script can read keeps you logged in.'); }
    add({ name, channel, address }) { return this.told('POST', '/my/receivers', 'answer', async () => this.take(await call('POST', 'my/receivers', { name, channel, address: channel === 'PUSH' ? null : address })), p => `${p.name} is saved. One question goes out, and nothing else until they say yes.`); }
    remove(p) { return this.told('DELETE', '/my/receivers/' + p.id.slice(0, 8), null, async () => { await call('DELETE', 'my/receivers/' + p.id); p.removed = true; return { status: 204 }; }, `${p.name} is off the list. The row stays, so adding them again can't send a second question.`); }
    answer(p, yes) { return this.told('POST', '/invitations/' + p.invite.slice(0, 4) + '…', yes ? 'answer' : 'yes', async () => { const r = await call('POST', 'invitations/' + p.invite, { yes, subscription: yes && p.channel === 'PUSH' ? JSON.stringify({ endpoint: 'https://fcm.googleapis.com/fcm/send/demo-' + p.id, keys: { p256dh: 'demo', auth: 'demo' } }) : null }); p.answer = r.answer; return p; }, yes ? `${p.name} pressed yes. You can write to them now.` : `${p.name} said no. Even a message that is already waiting won't go to them.`); }
    draft(wish) { return this.told('POST', '/my/drafts', 'draft', () => call('POST', 'my/drafts', { text: wish }), d => d.added.length ? `A draft came back. It has ${d.added.join(' and ')} in it, and you never said that.` : 'A draft came back, with nothing in it that you didn\'t say.'); }
    keep(v) { const old = this.mailings.find(m => m.id === v.id), m = old || {}; Object.assign(m, { id: v.id, text: v.content, status: 202, lines: v.lines.map(l => ({ ...l, p: this.people.find(p => p.id === l.receiver) || { name: l.name, answer: 'YES' } })) }); if (!old) this.mailings.unshift(m); return m; }
    send({ people, text, key }) { return this.told('POST', '/my/messages', 'mailing', async () => { if (!people.length) throw fail('Pick somebody who said yes.'); const v = await call('POST', 'my/messages', { receivers: people.map(p => p.id), content: text }, { 'Idempotency-Key': key }), known = this.mailings.some(m => m.id === v.id), m = this.keep(v); m.copy = known; this.wait = 400; return m; }, m => m.copy ? 'The same key as before, so this is the first message again. Nobody gets it twice.' : `${m.lines.length} ${m.lines.length > 1 ? 'rows and ' + m.lines.length + ' tickets' : 'row and one ticket'}, saved in one transaction. 202 means "we have it".`); }
    retry(m) { return this.told('POST', `/my/messages/${m.id.slice(0, 8)}/retry`, 'again', async () => { const r = await call('POST', `my/messages/${m.id}/retry`); await this.look(); return r; }, r => `${r.again} going round again. Everybody else is left alone.`); }
    async tick(ms) { this.wait -= ms; if (this.wait > 0 || this.asking || !this.busy) return; this.asking = true; try { await this.look(); this.wait = 700; } catch { this.wait = 3000; } this.asking = false; }
    async look() {
      const before = new Map(this.mailings.flatMap(m => m.lines.map(l => [m.id + l.receiver, l.status])));
      for (const v of [...await call('GET', 'my/messages')].reverse()) { const m = this.keep(v); for (const l of m.lines) { const was = before.get(m.id + l.receiver); if (was === undefined || was === l.status) continue; if (l.status === 'SENT') this.note('SQL', 'notifications', 'SENT', `${l.name} has it.`, 'claim'); if (l.status === 'DLQ') this.note('KAFKA', 'notifications.' + l.channel.toLowerCase() + '-dlq', 'DLQ', `${l.name}: ${l.problem}. It waits here with the reason.`, 'dead'); } }
      for (const p of await call('GET', 'my/receivers')) await this.take(p);
    }
    status(m) { const AT = { PENDING: 'topic', PROCESSING: 'sending', RETRYING: 'retry', SENT: 'done', BOUNCED: 'dlq', DLQ: 'dlq' }; return m.lines.map(l => ({ ...l, at: AT[l.status] })); }
    get busy() { return this.mailings.some(m => m.lines.some(l => ['PENDING', 'PROCESSING', 'RETRYING'].includes(l.status))); }
  }
  Object.assign(window.Gate, { SimAccounts, RealAccounts, draftRules: { added, write }, STOP });
})();
