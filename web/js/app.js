// Helpers used on many pages.

// Sends the visitor to the login page if they are not logged in. Returns the username otherwise.
async function requireLogin() {
  try {
    const me = await api.get('/api/me');
    return me.username;
  } catch (e) {
    window.location.href = '/pages/login.html';
    return null;
  }
}

async function logout() {
  await api.post('/api/logout');
  window.location.href = '/pages/login.html';
}

// Shows a message in an element with class "alert".
function showMessage(el, text, type = 'error') {
  el.textContent = text;
  el.className = 'alert show alert-' + type;
}

// Escapes text before it is put into HTML (stops users from injecting HTML).
function esc(value) {
  return String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

// 1.0 -> "1", 1.5 -> "1.5"
function fmt1(n) {
  const v = Number(n);
  return Number.isInteger(v) ? String(v) : v.toFixed(1);
}

function setRing(el, percent) {
  const p = Math.max(0, Math.min(100, Math.round(percent || 0)));
  el.style.setProperty('--p', p);
  el.querySelector('span').textContent = p + '%';
}

// "120 kcal · C 20g · P 3g · F 4g"
function nutrientLine(kcal, carbs, protein, fat) {
  return Math.round(kcal) + ' kcal · C ' + fmt1(carbs) + 'g · P ' + fmt1(protein) + 'g · F ' + fmt1(fat) + 'g';
}

// 1350 -> "10:30 PM"
function fmtMinutes(min) {
  if (min === null || min === undefined) return '-';
  const h = Math.floor(min / 60), m = min % 60;
  return ((h % 12) || 12) + ':' + String(m).padStart(2, '0') + ' ' + (h < 12 ? 'AM' : 'PM');
}

// 1350 -> "22:30" (for <input type="time">)
function toTimeInput(min) {
  if (min === null || min === undefined) return '';
  return String(Math.floor(min / 60)).padStart(2, '0') + ':' + String(min % 60).padStart(2, '0');
}

// 7.25 -> "7h 15m"
function fmtHours(hours) {
  const total = Math.round(hours * 60);
  return Math.floor(total / 60) + 'h ' + String(total % 60).padStart(2, '0') + 'm';
}

// Small pop-up message at the bottom of the screen.
function toast(text, isError = false) {
  const el = document.createElement('div');
  el.className = 'toast' + (isError ? ' error' : '');
  el.textContent = text;
  document.body.appendChild(el);
  setTimeout(() => el.remove(), 2600);
}

// Opens a modal. Returns { body, foot, close }. Click outside or press Escape to close.
function openModal(title) {
  const back = document.createElement('div');
  back.className = 'modal-back';
  back.innerHTML = '<div class="modal" role="dialog" aria-modal="true"><div class="modal-head"><h3></h3>' +
    '<button class="icon-btn" aria-label="Close">✕</button></div><div class="modal-body"></div><div class="modal-foot"></div></div>';
  back.querySelector('h3').textContent = title;
  const close = () => { back.remove(); document.removeEventListener('keydown', onKey); };
  const onKey = (e) => { if (e.key === 'Escape') close(); };
  back.addEventListener('mousedown', (e) => { if (e.target === back) close(); });
  back.querySelector('.icon-btn').addEventListener('click', close);
  document.addEventListener('keydown', onKey);
  document.body.appendChild(back);
  const foot = back.querySelector('.modal-foot');
  return { body: back.querySelector('.modal-body'), foot, close, hideFoot() { foot.style.display = 'none'; } };
}

// Runs an API call and shows an error toast if it fails. Returns the result or null.
async function attempt(promise) {
  try { return await promise; } catch (e) { toast(e.message, true); return null; }
}

// ---------- Voice input (browser speech recognition, no server needed) ----------
const VOICE_LANG_KEY = 'healthsync-voice-lang';

function voiceSupported() {
  return Boolean(window.SpeechRecognition || window.webkitSpeechRecognition);
}

// 'bn-BD' (Bangla) or 'en-US'. Saved so the dashboard and the chat use the same choice.
function voiceLang() {
  try { return localStorage.getItem(VOICE_LANG_KEY) || 'bn-BD'; } catch (e) { return 'bn-BD'; }
}

function setVoiceLang(lang) {
  try { localStorage.setItem(VOICE_LANG_KEY, lang); } catch (e) { /* ignore */ }
}

// Listens once and calls onText(text) with what was said. Returns a function that stops listening.
function listenOnce(button, onText) {
  const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!Recognition) { toast('Voice input is not supported in this browser. Try Chrome.', true); return () => {}; }
  const rec = new Recognition();
  rec.lang = voiceLang();
  rec.interimResults = false;
  rec.maxAlternatives = 1;
  button.classList.add('listening');
  button.setAttribute('aria-pressed', 'true');
  const done = () => { button.classList.remove('listening'); button.setAttribute('aria-pressed', 'false'); };
  rec.onresult = (event) => {
    const text = event.results[0][0].transcript;
    if (text) onText(text);
  };
  rec.onerror = (event) => {
    if (event.error === 'not-allowed') toast('Please allow microphone access to use voice input.', true);
    else if (event.error !== 'no-speech' && event.error !== 'aborted') toast('Could not hear that. Please try again.', true);
  };
  rec.onend = done;
  try { rec.start(); } catch (e) { done(); }
  toast(rec.lang === 'bn-BD' ? 'বলুন… (Bangla)' : 'Listening… (English)');
  return () => rec.stop();
}
