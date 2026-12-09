// Standalone chat page retained for compatibility; replies come from the local agent.
const $ = (id) => document.getElementById(id);

// Escape first (safe), then allow **bold**, bullet lines and line breaks.
function formatReply(text) {
  return esc(text)
    .replace(/\*\*(.+?)\*\*/g, '<b>$1</b>')
    .replace(/^\s*[*•-]\s+/gm, '• ')
    .replace(/\n/g, '<br>');
}

function addBubble(role, text, source) {
  const div = document.createElement('div');
  div.className = 'bubble ' + role;
  div.innerHTML = role === 'user' ? esc(text) : formatReply(text);
  if (role === 'model' && source) {
    const s = document.createElement('span');
    s.className = 'src';
    s.textContent = 'Built-in coach';
    div.appendChild(s);
  }
  $('log').appendChild(div);
  $('log').scrollTop = $('log').scrollHeight;
  return div;
}

function setStatus() {
  $('status').textContent = 'Built-in coach';
}

async function send(text) {
  const message = text.trim();
  if (!message) return;
  $('msg').value = '';
  addBubble('user', message);
  const typing = addBubble('model typing', 'Thinking…');
  $('send').disabled = true;
  try {
    const res = await api.post('/api/chat', { message });
    typing.remove();
    addBubble('model', res.reply.text, res.reply.source);
    api.get('/api/chat').then(() => setStatus()).catch(() => {});
  } catch (e) {
    typing.remove();
    toast(e.message, true);
  }
  $('send').disabled = false;
  $('msg').focus();
}

$('form').addEventListener('submit', (e) => { e.preventDefault(); send($('msg').value); });
$('quick').addEventListener('click', (e) => { if (e.target.dataset.q) send(e.target.dataset.q); });
$('btn-clear').addEventListener('click', async () => {
  if (!confirm('Delete your whole chat history?')) return;
  if (await attempt(api.post('/api/chat/clear'))) { $('log').innerHTML = ''; welcome(); toast('Chat cleared'); }
});

function welcome() {
  addBubble('model', "Hi! I'm your HealthSync Coach. Ask me what to eat, which workout to do, or how your week is going.");
}

(async function () {
  const username = await requireLogin();
  if (!username) return;
  renderNav('coach');
  try {
    const h = await api.get('/api/chat');
    setStatus();
    if (!h.messages.length) welcome();
    h.messages.forEach((m) => addBubble(m.role, m.text, m.source));
  } catch (e) { toast(e.message, true); }
})();
