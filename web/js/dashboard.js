// Dashboard page: fills the four stat cards and the goals card from /api/dashboard.
let ramadanCountdownTimer = null;

function setBar(id, percent) {
  document.getElementById(id).style.width = Math.max(0, Math.min(percent, 100)) + '%';
}

function formatCountdown(seconds) {
  const total = Math.max(0, Math.floor(seconds));
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const remainingSeconds = total % 60;
  if (hours) return hours + 'h ' + minutes + 'm ' + remainingSeconds + 's';
  if (minutes) return minutes + 'm ' + remainingSeconds + 's';
  return remainingSeconds + 's';
}

async function loadRamadan() {
  const banner = document.getElementById('ramadan-banner');
  const title = document.getElementById('ramadan-title');
  const countdown = document.getElementById('ramadan-countdown');
  const hours = document.getElementById('ramadan-hours');
  const warning = document.getElementById('ramadan-warning');
  if (ramadanCountdownTimer) clearInterval(ramadanCountdownTimer);
  const data = await api.get('/api/ramadan');

  if (!data.enabled) {
    banner.hidden = true;
    return;
  }
  banner.hidden = false;
  warning.textContent = (data.warnings || []).join(' ');

  if (data.daysUntilStart > 0) {
    title.textContent = 'Ramadan starts in ' + data.daysUntilStart +
      (data.daysUntilStart === 1 ? ' day' : ' days');
    countdown.textContent = '';
    hours.textContent = '';
    return;
  }
  if (data.ended) {
    title.textContent = 'Ramadan has ended';
    countdown.textContent = '';
    hours.textContent = '';
    return;
  }

  title.textContent = 'Ramadan Day ' + data.dayNumber + ' of 30';
  hours.textContent = 'Fasting window: ' + Number(data.fastingHours).toFixed(1) + ' hours';
  let secondsLeft = Math.max(0, Number(data.secondsToNext) || 0);
  const updateCountdown = () => {
    if (secondsLeft <= 0) {
      countdown.textContent = 'Updating...';
      clearInterval(ramadanCountdownTimer);
      setTimeout(() => loadRamadan().catch((e) => toast(e.message, true)), 0);
      return;
    }
    countdown.textContent = data.countdownLabel + ' ' + formatCountdown(secondsLeft);
    secondsLeft -= 1;
  };
  updateCountdown();
  ramadanCountdownTimer = setInterval(updateCountdown, 1000);
}

async function loadDashboard() {
  const d = await api.get('/api/dashboard');
  const hour = new Date().getHours();
  document.getElementById('greeting-text').textContent =
    hour < 12 && hour >= 5 ? 'Good morning' : hour < 18 && hour >= 12 ? 'Good afternoon' : 'Good evening';
  document.getElementById('username').textContent = d.name;
  document.getElementById('quick-cup').style.display = d.ramadanActive ? 'none' : '';
  document.getElementById('setup-note').style.display = d.profileComplete ? 'none' : 'block';
  if (!d.profileComplete) document.getElementById('setup-note').classList.add('show');

  const cal = d.calories;
  document.getElementById('cal-value').textContent = cal.eaten.toLocaleString();
  setBar('cal-bar', cal.eaten * 100 / cal.goal);
  setRing(document.getElementById('cal-ring'), cal.eaten * 100 / cal.goal);
  document.getElementById('cal-hint').textContent = 'of ' + cal.goal.toLocaleString() + ' kcal goal';

  const w = d.water;
  document.getElementById('water-value').textContent = w.cups + ' cups';
  setBar('water-bar', w.cups * 100 / w.goalCups);
  setRing(document.getElementById('water-ring'), w.cups * 100 / w.goalCups);
  document.getElementById('water-hint').textContent = 'of ' + fmt1(w.goalCups) + ' cups goal';

  const wo = d.workout;
  document.getElementById('workout-value').textContent = wo.done + ' / ' + wo.total;
  setBar('workout-bar', wo.total ? wo.done * 100 / wo.total : 0);
  setRing(document.getElementById('workout-ring'), wo.total ? wo.done * 100 / wo.total : 0);
  document.getElementById('workout-hint').textContent = wo.todaysSplit === 'Rest' ? 'Today is a rest day' : "Today's split: " + wo.todaysSplit;

  const sl = d.sleep;
  document.getElementById('sleep-value').textContent = sl.hours + ' h';
  setBar('sleep-bar', sl.hours * 100 / sl.goal);
  setRing(document.getElementById('sleep-ring'), sl.hours * 100 / sl.goal);
  document.getElementById('sleep-hint').textContent = 'goal ' + sl.goal + ' hours';

  document.getElementById('goal-cal').textContent = d.goals.calories.toLocaleString() + ' kcal';
  document.getElementById('goal-water').textContent = fmt1(d.goals.waterCups) + ' cups';
  document.getElementById('goal-sleep').textContent = d.goals.sleepSuggestion;
  document.querySelectorAll('.skeleton').forEach((el) => el.classList.remove('skeleton'));
}

async function loadRestDaySuggestion() {
  const report = await api.get('/api/report');
  const hasRestWarning = Array.isArray(report.warnings) &&
    report.warnings.some((warning) => warning.type === 'REST');
  document.getElementById('rest-day-suggestion').hidden = !hasRestWarning;
}

async function loadCatchupTaskCount() {
  const data = await api.get('/api/catchups');
  const pending = (data.items || []).filter((item) => item.status === 'PENDING').length;
  const line = document.getElementById('catchup-tasks-left');
  line.hidden = pending === 0;
  line.textContent = pending + ' catch-up task' + (pending === 1 ? '' : 's') + ' left';
}

// ---------- Streak + activity calendar ----------
async function loadStreak() {
  const data = await api.get('/api/streak');
  const current = data.currentStreak;
  document.getElementById('streak-current').textContent = current;
  document.getElementById('streak-unit').textContent = current === 1 ? 'day' : 'days';
  document.getElementById('streak-best').textContent = data.bestStreak;
  document.getElementById('active-days').textContent = data.activeDays;
  document.getElementById('streak-flame').classList.toggle('lit', current > 0);
  document.getElementById('streak-note').textContent =
    current === 0 ? 'Log anything today to start a streak.'
    : !data.loggedToday ? 'Log something today to keep your streak alive! 🔥'
    : current >= data.bestStreak && current > 1 ? 'This is your best streak ever. Keep going!'
    : 'Nice! You logged today.';

  // Columns are weeks (Saturday first, like the weekly check-in), rows are days.
  const map = document.getElementById('heatmap');
  const days = data.days;
  const first = new Date(days[0].date + 'T00:00:00');
  const offset = (first.getDay() + 1) % 7; // Saturday = 0
  const cells = [];
  for (let i = 0; i < offset; i++) cells.push('<i class="future"></i>');
  days.forEach((day, index) => {
    const label = new Date(day.date + 'T00:00:00').toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
    const what = ['nothing logged', '1 habit logged', '2 habits logged', 'food, water and sleep logged'][day.level];
    cells.push('<i data-l="' + day.level + '"' + (index === days.length - 1 ? ' class="today"' : '') +
      ' title="' + label + ': ' + what + '"></i>');
  });
  map.innerHTML = cells.join('');
  map.parentElement.scrollLeft = map.scrollWidth;
}

// ---------- Quick log: sends the text through the chat agent, which logs it and offers Undo ----------
function initQuickLog() {
  const form = document.getElementById('ql-form');
  const input = document.getElementById('ql-input');
  const send = async (text) => {
    const message = String(text || '').trim();
    if (!message) { input.focus(); return; }
    if (!window.HealthSyncChat) { toast('Chat is still loading, try again in a second.', true); return; }
    input.value = '';
    await window.HealthSyncChat.send(message);
    loadDashboard().catch(() => {});
    loadStreak().catch(() => {});
  };
  form.addEventListener('submit', (e) => { e.preventDefault(); send(input.value); });
  document.querySelectorAll('.ql-chip[data-say]').forEach((chip) => chip.addEventListener('click', () => send(chip.dataset.say)));

  const mic = document.getElementById('ql-mic');
  if (voiceSupported()) {
    mic.hidden = false;
    mic.addEventListener('click', () => listenOnce(mic, (text) => { input.value = text; send(text); }));
  }
}

(async function () {
  const username = await requireLogin();
  if (!username) return;
  renderNav('dashboard');
  document.getElementById('quick-cup').addEventListener('click', async () => {
    if (await attempt(api.post('/api/water/add'))) { toast('+1 cup 💧'); loadDashboard(); loadStreak().catch(() => {}); }
  });
  initQuickLog();
  loadDashboard().catch((e) => toast(e.message, true));
  loadStreak().catch((e) => console.error('Could not load streak.', e));
  loadRamadan().catch((e) => toast(e.message, true));
  loadRestDaySuggestion().catch((e) => console.error('Could not load recovery warning.', e));
  loadCatchupTaskCount().catch((e) => console.error('Could not load catch-up tasks.', e));
})();
