/* The page behind an invitation. The secret stands after the # in the address, so it never reaches a server log. */
(() => {
  const { call, subscribe } = window.Gate, $ = s => document.querySelector(s), secret = location.hash.slice(1), KIND = { EMAIL: 'emails', SMS: 'texts', PUSH: 'push messages' };
  const show = i => {
    $('#ask').textContent = i.answer === 'YES' ? `${i.from} can send you messages.` : i.answer === 'NO' ? `${i.from} can't send you messages.` : `${i.from} would like to send you messages.`;
    $('#more').textContent = i.answer === 'BOUNCED' ? 'Messages to this address came back, so nothing is sent to it.' : i.channel === 'PUSH' ? 'They would come as push messages to this browser.' : `They would come as ${KIND[i.channel]} to ${i.address}.`;
    $('#buttons').hidden = i.answer === 'BOUNCED'; $('#yes').hidden = i.answer === 'YES'; $('#no').hidden = i.answer === 'NO'; $('#no').textContent = i.answer === 'YES' ? 'Stop the messages' : 'No'; $('#yes').textContent = i.answer === 'NO' ? 'Allow them after all' : 'Yes'; return i;
  };
  let invitation = null; const say = t => { $('#says').textContent = t; };
  const answer = async yes => { say(''); try { const subscription = yes && invitation.channel === 'PUSH' ? await subscribe(invitation.pushKey) : null; invitation = show(await call('POST', '/invitations/' + secret, { yes, subscription })); say(yes ? 'Thanks. You can change your mind here at any time.' : 'Done. Nothing more comes from them.'); } catch (e) { say(e.message); } };
  $('#yes').addEventListener('click', () => answer(true)); $('#no').addEventListener('click', () => answer(false));
  const start = async () => { try { if (!/^[\w-]{8,24}$/.test(secret)) throw new Error('This link is not complete.'); invitation = show(await call('GET', '/invitations/' + secret)); } catch (e) { $('#ask').textContent = 'This link doesn\'t work.'; say(e.message); } };
  start();
})();
