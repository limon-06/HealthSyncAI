// Sleep page: sleep log, bedtime / wake-up schedules and in-page alarms.
const $ = (id) => document.getElementById(id);
let state = null;

function localToday() {
  const d = new Date();
  return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
}

async function load() {
  state = await api.get('/api/sleep');
  $('goal').textContent = state.goalHours;
  $('suggest').textContent = state.suggestion;
  $('ramadan-sleep-note').hidden = !state.ramadanMode;
  const sehriAlarm = state.schedules.find((schedule) => schedule.ramadanSehriAlarm && schedule.wakeAlarm);
  $('sehri-alarm-status').hidden = !sehriAlarm;
  if (sehriAlarm) $('sehri-alarm-status').textContent = 'Sehri alarm is set for ' + fmtMinutes(sehriAlarm.wakeMinutes) + ' (40 minutes before Sehri).';
  $('slept').textContent = fmtHours(state.sleptToday);
  $('slept-bar').style.width = Math.min(state.sleptToday * 100 / state.goalHours, 100) + '%';
  const short = state.goalHours - state.sleptToday;
  $('goal-line').textContent = state.sleptToday === 0 ? 'Nothing logged for today yet.'
    : short <= 0 ? 'Goal reached! 🎉' : fmtHours(short) + ' short of your goal';
  renderLogs();
  renderSchedules();
}

function renderLogs() {
  if (!state.logs.length) { $('logs').innerHTML = '<div class="empty">No sleep logged yet. Log last night to start building your history.</div>'; return; }
  $('logs').innerHTML = '<div class="rows">' + state.logs.map((l) =>
    '<div class="row-item" data-id="' + esc(l.id) + '"><div class="grow"><div class="title">' + esc(l.date) + ' · ' + fmtHours(l.hours) + '</div>' +
    '<div class="sub">' + esc(l.bedTime) + ' → ' + esc(l.wakeTime) + ' · <span class="stars">' + '★'.repeat(l.quality) + '☆'.repeat(5 - l.quality) + '</span></div></div>' +
    '<button class="icon-btn danger" data-act="delete" aria-label="Delete">🗑</button></div>').join('') + '</div>';
}

function renderSchedules() {
  if (!state.schedules.length) { $('schedules').innerHTML = '<div class="empty">No sleep schedule yet. Add one for your weekdays or weekends.</div>'; return; }
  $('schedules').innerHTML = '<div class="rows">' + state.schedules.map((s) =>
    '<div class="row-item" data-id="' + esc(s.id) + '"><div class="grow"><div class="title">' + esc(s.label) + '</div>' +
    '<div class="sub">🛏 Bed ' + fmtMinutes(s.bedMinutes) + (s.bedAlarm ? ' 🔔' : '') + ' · ☀️ Wake ' + fmtMinutes(s.wakeMinutes) + (s.wakeAlarm ? ' 🔔' : '') + '</div></div>' +
    '<button class="btn btn-ghost btn-sm" data-act="edit">Edit</button><button class="icon-btn danger" data-act="delete" aria-label="Delete">🗑</button></div>').join('') + '</div>';
}

$('log-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const res = await attempt(api.post('/api/sleep/log', {
    bedTime: $('bed').value, wakeTime: $('wake').value, quality: $('quality').value, date: $('date').value
  }));
  if (res) { toast('Slept ' + fmtHours(res.hours) + ' 😴'); load(); }
});

$('logs').addEventListener('click', async (e) => {
  const b = e.target.closest('button[data-act="delete"]');
  if (b && await attempt(api.post('/api/sleep/delete', { id: b.closest('.row-item').dataset.id }))) load();
});

$('schedules').addEventListener('click', async (e) => {
  const b = e.target.closest('button[data-act]');
  if (!b) return;
  const id = b.closest('.row-item').dataset.id;
  if (b.dataset.act === 'delete') { if (await attempt(api.post('/api/sleep/schedule/delete', { id }))) load(); }
  else openSchedule(state.schedules.find((s) => s.id === id));
});
$('btn-sched').addEventListener('click', () => openSchedule(null));
$('btn-sehri-alarm').addEventListener('click', async () => {
  if ('Notification' in window && Notification.permission === 'default') Notification.requestPermission();
  const result = await attempt(api.post('/api/sleep/ramadan-alarm'));
  if (result) {
    toast('Sehri alarm set for ' + fmtMinutes(result.schedule.wakeMinutes));
    await load();
  }
});

function openSchedule(existing) {
  const m = openModal(existing ? 'Edit schedule' : 'New schedule');
  const used = new Set(state.schedules.filter((s) => !s.ramadanSehriAlarm && (!existing || s.id !== existing.id))
    .flatMap((s) => s.days));
  const picked = new Set(existing ? existing.days : []);
  m.body.innerHTML = '<div class="field"><label>Days</label><div class="day-picker">' + state.weekCodes.map((code, i) =>
    '<label title="' + (used.has(code) ? 'Already in another schedule' : state.weekNames[i]) + '"><input type="checkbox" value="' + code + '"' +
    (picked.has(code) ? ' checked' : '') + (used.has(code) ? ' disabled' : '') + '><span style="' + (used.has(code) ? 'opacity:0.4' : '') + '">' + state.weekNames[i].slice(0, 3) + '</span></label>').join('') + '</div></div>' +
    '<div class="field-row"><div class="field"><label>Bedtime (optional)</label><input type="time" id="s-bed" value="' + toTimeInput(existing ? existing.bedMinutes : 1350) + '"></div>' +
    '<div class="field"><label>Wake-up (optional)</label><input type="time" id="s-wake" value="' + toTimeInput(existing ? existing.wakeMinutes : 390) + '"></div></div>' +
    '<label class="check"><input type="checkbox" id="s-bed-alarm"' + (existing && existing.bedAlarm ? ' checked' : '') + '> Bedtime reminder</label>' +
    '<label class="check"><input type="checkbox" id="s-wake-alarm"' + (existing && existing.wakeAlarm ? ' checked' : '') + '> Wake-up alarm</label>';
  m.foot.innerHTML = '<button class="btn btn-ghost btn-sm" id="cancel">Cancel</button><button class="btn btn-sm" id="save">Save</button>';
  m.foot.querySelector('#cancel').addEventListener('click', m.close);
  m.foot.querySelector('#save').addEventListener('click', async () => {
    const days = [...m.body.querySelectorAll('.day-picker input:checked')].map((i) => i.value).join(',');
    const wantsAlarm = m.body.querySelector('#s-bed-alarm').checked || m.body.querySelector('#s-wake-alarm').checked;
    if (wantsAlarm && 'Notification' in window && Notification.permission === 'default') Notification.requestPermission();
    const res = await attempt(api.post('/api/sleep/schedule', {
      id: existing ? existing.id : '', days, bedTime: m.body.querySelector('#s-bed').value, wakeTime: m.body.querySelector('#s-wake').value,
      bedAlarm: m.body.querySelector('#s-bed-alarm').checked, wakeAlarm: m.body.querySelector('#s-wake-alarm').checked
    }));
    if (res) { toast('Schedule saved'); m.close(); load(); }
  });
}

// ---------- Alarms (work while this page is open) ----------
const fired = new Set();
const DAY_CODES = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT'];

function dhakaClockParts(date) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Asia/Dhaka', year: 'numeric', month: '2-digit', day: '2-digit',
    weekday: 'short', hour: '2-digit', minute: '2-digit', hourCycle: 'h23'
  }).formatToParts(date);
  const value = (type) => parts.find((part) => part.type === type).value;
  return {
    date: value('year') + '-' + value('month') + '-' + value('day'),
    day: value('weekday').slice(0, 3).toUpperCase(),
    minutes: Number(value('hour')) * 60 + Number(value('minute'))
  };
}

function isRamadanAlarmDate(date) {
  if (!state.ramadanEnabled || !state.ramadanStartDate) return false;
  const elapsed = Math.floor((Date.parse(date + 'T00:00:00Z') -
    Date.parse(state.ramadanStartDate + 'T00:00:00Z')) / 86400000);
  return elapsed >= 0 && elapsed < 30;
}

function ring(text) {
  toast('⏰ ' + text);
  if ('Notification' in window && Notification.permission === 'granted') new Notification('HealthSync AI', { body: text });
}

function checkAlarms() {
  if (!state) return;
  const now = new Date();
  const localMinutes = now.getHours() * 60 + now.getMinutes();
  const localDay = DAY_CODES[now.getDay()];
  const dhaka = dhakaClockParts(now);
  for (const s of state.schedules) {
    const isSehriAlarm = s.ramadanSehriAlarm === true;
    if (isSehriAlarm && !isRamadanAlarmDate(dhaka.date)) continue;
    const minutes = isSehriAlarm ? dhaka.minutes : localMinutes;
    const today = isSehriAlarm ? dhaka.day : localDay;
    const alarmDate = isSehriAlarm ? dhaka.date : localToday();
    if (!s.days.includes(today)) continue;
    const wakeMessage = isSehriAlarm
      ? 'Sehri alarm: time to prepare; Sehri is at ' + fmtMinutes((s.wakeMinutes + 40) % 1440) + '.'
      : 'Good morning! Time to wake up.';
    const checks = [['bed', s.bedAlarm, s.bedMinutes, 'Time to wind down. Bedtime is ' + fmtMinutes(s.bedMinutes) + '.'],
                    ['wake', s.wakeAlarm, s.wakeMinutes, wakeMessage]];
    for (const [kind, on, at, text] of checks) {
      const key = s.id + kind + alarmDate + at;
      if (on && at === minutes && !fired.has(key)) { fired.add(key); ring(text); }
    }
  }
}

(async function () {
  const username = await requireLogin();
  if (!username) return;
  renderNav('sleep');
  $('date').value = localToday();
  $('date').max = localToday();
  await load().catch((e) => toast(e.message, true));
  setInterval(checkAlarms, 15000);
})();
