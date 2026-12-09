// Progress page: weekly (Mon-Sun) and monthly (per week) bar charts from /api/progress.
const CARDS = [
  { key: 'kcal', title: 'Calories', unit: 'kcal', cls: '', targetText: (t) => Math.round(t).toLocaleString() + ' kcal goal', fmt: (v) => Math.round(v).toLocaleString() },
  { key: 'water', title: 'Water', unit: 'L', cls: 'water', targetText: (t) => t.toFixed(2) + ' L goal', fmt: (v) => v.toFixed(2) },
  { key: 'sleep', title: 'Sleep', unit: 'h', cls: 'sleep', targetText: (t) => t + ' h goal', fmt: (v) => v.toFixed(1) }
];
const mode = { kcal: 'weekly', water: 'weekly', sleep: 'weekly' };
let report = null;
let weeklyReport = null;
let weights = [];

function todayDhaka() {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Dhaka', year: 'numeric', month: '2-digit', day: '2-digit'
  }).formatToParts(new Date());
  const value = (type) => parts.find((part) => part.type === type).value;
  return value('year') + '-' + value('month') + '-' + value('day');
}

function showDate(date) {
  const [year, month, day] = date.split('-').map(Number);
  return new Date(Date.UTC(year, month - 1, day)).toLocaleDateString(undefined, {
    timeZone: 'UTC', month: 'short', day: 'numeric', year: 'numeric'
  });
}

function shiftedDate(date, days) {
  const value = new Date(date + 'T00:00:00Z');
  value.setUTCDate(value.getUTCDate() + days);
  return value.toISOString().slice(0, 10);
}

function statusLabel(status) {
  return ({
    good: 'Good',
    ok: 'OK',
    low: 'Needs attention',
    none: 'Not enough data',
    habits: 'Habits only'
  })[status] || 'Not enough data';
}

function metricRow(title, status, detail) {
  return '<div class="checkin-row checkin-' + esc(status) + '">' +
    '<div class="checkin-metric"><b>' + esc(title) + '</b><span>' + esc(detail) + '</span></div>' +
    '<span class="checkin-status">' + esc(statusLabel(status)) + '</span></div>';
}

function renderWeekly() {
  if (!weeklyReport) return;
  const r = weeklyReport;
  const weight = r.weight;
  let weightDetail = 'Log weight on two dates at least 3 days apart for a trend.';
  if (r.weightJudgementSkipped) weightDetail = 'Habits only; weight change is not judged for this profile.';
  else if (weight.judged) {
    const change = Number(weight.changeKg);
    weightDetail = Number(weight.startKg).toFixed(1) + ' → ' + Number(weight.endKg).toFixed(1) +
      ' kg · ' + (change > 0 ? '+' : '') + change.toFixed(1) + ' kg/week';
  } else if (weight.hasData) {
    weightDetail = weight.logs < 2
      ? 'One weight logged; add another at least 3 days apart.'
      : 'At least 3 days between weight logs are needed for a weekly trend.';
  }

  const rows = [
    metricRow('Weight', weight.status, weightDetail),
    metricRow('Calories', r.statuses.calories, r.calorieDaysLogged
      ? r.calorieDaysHit + ' of ' + r.calorieDaysLogged + ' logged food days within ±10% of goal'
      : 'Log meals to compare days with your calorie goal'),
    metricRow('Water', r.statuses.water, r.waterDaysLogged
      ? r.waterDaysHit + ' of ' + r.waterDaysLogged + ' logged days met your water goal'
      : 'Log water to track hydration days'),
    metricRow('Sleep', r.statuses.sleep, r.avgSleepHours === null
      ? 'Log sleep to get a weekly average'
      : Number(r.avgSleepHours).toFixed(1) + ' h average · goal ' + r.sleepGoalHours + ' h'),
    metricRow('Workout', r.statuses.workout, r.workoutsPlanned
      ? r.workoutsDone + ' of ' + r.workoutsPlanned + ' planned training days completed'
      : 'Set your weekly split to track workout days')
  ].join('');
  const insights = r.insights.map((line) => '<li>' + esc(line) + '</li>').join('');
  const missing = r.missingData
    ? '<p class="checkin-missing">Not enough activity data yet. Log meals, water, sleep, or workouts to build your first check-in.</p>'
    : '';
  const warnings = r.weekEnd >= todayDhaka() && Array.isArray(r.warnings) ? r.warnings : [];
  const warningBox = warnings.length
    ? '<div class="overwork-warning" role="status"><h3>Recovery reminders</h3><ul>' +
      warnings.map((warning) => '<li><b>' + esc(warning.type) + ':</b> ' + esc(warning.message) + '</li>').join('') +
      '</ul></div>'
    : '';
  // A brand-new user would otherwise see a discouraging "0" score; show what unlocks it instead.
  const score = r.goalScore === null || r.missingData ? '—' : esc(r.goalScore);
  const scoreNote = r.missingData
    ? 'Your score appears once you log a few days.'
    : 'Based on ' + esc(r.daysCounted) + ' day' + (r.daysCounted === 1 ? '' : 's') + ' · General wellness tips only, not medical advice.';
  const currentWeek = r.weekEnd >= todayDhaka();
  const catchupSummary = currentWeek && r.catchupsEligible !== false
    ? '<p class="catchup-summary">Missed ' + esc(r.missedCount || 0) + ', made up ' + esc(r.madeUpCount || 0) + '</p>'
    : '';

  document.getElementById('weekly-checkin').innerHTML =
    '<div class="card-head checkin-head"><div><h2>This Week</h2><p class="muted small">' +
    esc(showDate(r.weekStart)) + ' – ' + esc(showDate(r.weekEnd)) + ' · ' + esc(r.goalType) + '</p></div>' +
    '<div class="week-nav"><button class="btn btn-ghost btn-sm" type="button" data-week-shift="-7" aria-label="Previous week">← Previous</button>' +
    '<button class="btn btn-ghost btn-sm" type="button" data-week-shift="7" aria-label="Next week"' +
    (currentWeek ? ' disabled' : '') + '>Next →</button></div></div>' +
    '<div class="checkin-score"><strong>' + score + '</strong><span>Goal score</span><small>' + scoreNote + '</small></div>' +
    catchupSummary + warningBox + missing + '<div class="checkin-rows">' + rows + '</div>' +
    '<div class="checkin-insights"><h3>Weekly insights</h3><ul>' + insights + '</ul></div>';
}

async function loadWeekly(date) {
  weeklyReport = await api.get('/api/report?date=' + encodeURIComponent(date || todayDhaka()));
  renderWeekly();
}

function renderWeightChart() {
  const box = document.getElementById('weight-chart');
  if (!weights.length) {
    box.innerHTML = '<div class="empty">No weight entries yet. Log a weight above to start your trend.</div>';
    return;
  }
  if (weights.length === 1) {
    box.innerHTML = '<p class="weight-single">' + esc(showDate(weights[0].date)) + ' · ' +
      esc(Number(weights[0].kg).toFixed(1)) + ' kg. Add another entry to draw your trend.</p>';
    return;
  }
  const values = weights.map((entry) => Number(entry.kg));
  const low = Math.min(...values), high = Math.max(...values);
  const span = high - low || 1;
  const points = values.map((value, index) => {
    const x = 24 + index * 592 / (values.length - 1);
    const y = 155 - (value - low) / span * 120;
    return x.toFixed(1) + ',' + y.toFixed(1);
  });
  const circles = points.map((point) => {
    const [x, y] = point.split(',');
    return '<circle cx="' + x + '" cy="' + y + '" r="3.5"></circle>';
  }).join('');
  const first = weights[0], last = weights[weights.length - 1];
  box.innerHTML = '<svg class="weight-trend-chart" viewBox="0 0 640 180" role="img" aria-label="Weight trend from ' +
    esc(showDate(first.date)) + ' to ' + esc(showDate(last.date)) + '">' +
    '<line x1="20" y1="160" x2="620" y2="160" class="weight-chart-axis"></line>' +
    '<polyline points="' + points.join(' ') + '" class="weight-chart-line"></polyline>' +
    '<g class="weight-chart-points">' + circles + '</g></svg>' +
    '<div class="weight-chart-labels"><span>' + esc(showDate(first.date)) + ' · ' + esc(first.kg.toFixed(1)) +
    ' kg</span><span>' + esc(showDate(last.date)) + ' · ' + esc(last.kg.toFixed(1)) + ' kg</span></div>';
}

async function loadWeights() {
  const result = await api.get('/api/weight');
  weights = result.weights;
  renderWeightChart();
}

function average(values) {
  const real = values.filter((v) => v !== null);
  return real.length ? real.reduce((a, b) => a + b, 0) / real.length : null;
}

function chartHtml(card, data, monthly) {
  const values = monthly ? data.monthly : data.weekly;
  const labels = monthly ? data.monthLabels : data.weekLabels;
  const highlight = monthly ? report.currentWeekOfMonth : report.todayIndex;
  const max = Math.max(data.target * 1.25, ...values.map((v) => v || 0)) || 1;
  const targetBottom = (data.target / max) * 100;
  const cols = values.map((v) => {
    const h = v === null ? 2 : Math.max((v / max) * 100, 2);
    return '<div class="col">' + (v !== null ? '<div class="val">' + card.fmt(v) + '</div>' : '') +
      '<div class="bar ' + card.cls + (v === null ? ' empty-bar' : '') + '" style="height:' + h + '%"></div></div>';
  }).join('');
  const labelHtml = labels.map((l, i) => '<span class="' + (i === highlight ? 'today' : '') + '">' + esc(l) + '</span>').join('');
  return '<div class="chart"><div class="target-line" style="bottom:' + targetBottom + '%"></div>' + cols + '</div><div class="chart-labels">' + labelHtml + '</div>';
}

function render() {
  // Nothing logged this month at all: one friendly card instead of three empty charts.
  const anyData = CARDS.some((card) => {
    const data = report[card.key];
    return average(data.weekly) !== null || average(data.monthly) !== null;
  });
  if (!anyData) {
    document.getElementById('charts').innerHTML =
      '<div class="card charts-empty"><div class="charts-empty-art" aria-hidden="true"><span></span><span></span><span></span><span></span><span></span></div>' +
      '<h2>Your charts will grow here</h2><p class="muted">Log food, water or sleep for a few days and your weekly and monthly charts will appear.</p>' +
      '<a class="btn btn-sm" href="/pages/dashboard.html"><i class="fa-solid fa-plus" aria-hidden="true"></i> Log something now</a></div>';
    return;
  }
  document.getElementById('charts').innerHTML = CARDS.map((card) => {
    const data = report[card.key];
    const monthly = mode[card.key] === 'monthly';
    const values = monthly ? data.monthly : data.weekly;
    const avg = average(values);
    const sub = avg === null ? (monthly ? 'No data yet in ' + report.monthName : 'No data yet this week')
      : 'Average ' + card.fmt(avg) + ' ' + card.unit + ' per day' + (monthly ? ' (' + report.monthName + ')' : ' this week');
    return '<div class="card" data-key="' + card.key + '"><div class="card-head"><div><h2 style="margin-bottom:0.1rem">' + card.title + '</h2>' +
      '<div class="small muted">' + esc(sub) + '</div></div><div class="seg"><button data-mode="weekly"' + (monthly ? '' : ' class="active"') + '>Weekly</button>' +
      '<button data-mode="monthly"' + (monthly ? ' class="active"' : '') + '>Monthly</button></div></div>' + chartHtml(card, data, monthly) +
      '<div class="legend"><i></i>' + esc(card.targetText(data.target)) + '</div></div>';
  }).join('');
}

window.refreshProgressData = async function () {
  const weekStart = weeklyReport ? weeklyReport.weekStart : todayDhaka();
  report = await api.get('/api/progress');
  render();
  await loadWeekly(weekStart);
};

document.getElementById('charts').addEventListener('click', (e) => {
  const b = e.target.closest('button[data-mode]');
  if (!b) return;
  mode[b.closest('.card').dataset.key] = b.dataset.mode;
  render();
});

document.getElementById('weekly-checkin').addEventListener('click', async (event) => {
  const button = event.target.closest('button[data-week-shift]');
  if (!button || button.disabled || !weeklyReport) return;
  const date = shiftedDate(weeklyReport.weekStart, Number(button.dataset.weekShift));
  await loadWeekly(date).catch((error) => toast(error.message, true));
});

document.getElementById('weight-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const date = document.getElementById('weight-date').value;
  const kg = document.getElementById('weight-kg').value;
  const result = await attempt(api.post('/api/weight', { date, kg }));
  if (!result) return;
  document.getElementById('weight-kg').value = '';
  toast('Weight logged: ' + Number(result.weight.kg).toFixed(1) + ' kg');
  await loadWeights().catch((error) => toast(error.message, true));
  if (weeklyReport && date >= weeklyReport.weekStart && date <= weeklyReport.weekEnd) {
    await loadWeekly(weeklyReport.weekStart).catch((error) => toast(error.message, true));
  }
});

(async function () {
  const username = await requireLogin();
  if (!username) return;
  renderNav('progress');
  const today = todayDhaka();
  document.getElementById('weight-date').value = today;
  document.getElementById('weight-date').max = today;
  try { report = await api.get('/api/progress'); render(); } catch (e) { toast(e.message, true); }
  try { await loadWeekly(today); } catch (e) { toast(e.message, true); }
  try { await loadWeights(); } catch (e) { toast(e.message, true); }
})();
