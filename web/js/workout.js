// Workout page: weekly split, today's plan, exercise search (Free Exercise DB) and suggestions.
const $ = (id) => document.getElementById(id);
let state = null;
let catchupData = null;

async function load() {
  catchupData = await api.get('/api/catchups');
  state = await api.get('/api/workouts');
  $('ramadan-workout-note').hidden = !state.ramadanMode;
  $('ramadan-intensity').textContent = state.ramadanMode ? 'Intensity: ' + state.intensity : '';
  $('ramadan-workout-tip').textContent = state.ramadanTip || '';
  renderSplit();
  renderPlan();
  renderCatchups();
}

function renderSplit() {
  $('split').innerHTML = state.dayNames.map((day, i) => {
    const w = state.split[i];
    return '<div class="split-day' + (i === state.todayIndex ? ' today' : '') + (w === 'Rest' ? ' rest' : '') + '"><div class="d">' +
      esc(day.slice(0, 3)) + '</div><div class="w">' + esc(w) + '</div></div>';
  }).join('');
  const today = state.split[state.todayIndex];
  $('today-line').textContent = today === 'Rest' ? "Today is a rest day. Light activity is still great!" : "Today's focus: " + today;
}

function renderPlan() {
  const catchupIds = new Set((catchupData.items || []).map((item) => item.id));
  const items = state.items.filter((item) => !catchupIds.has(item.id) && !item.name.startsWith('Catch-up: '));
  const done = items.filter((i) => i.done).length;
  $('plan-count').textContent = done + ' / ' + items.length + ' done';
  $('plan-bar').style.width = (items.length ? done * 100 / items.length : 0) + '%';
  if (!items.length) {
    $('plan').innerHTML = '<div class="empty">Nothing planned yet. Add an exercise or browse suggestions to get started.</div>';
    return;
  }
  $('plan').innerHTML = '<div class="rows">' + items.map((it) =>
    '<div class="row-item' + (it.done ? ' done' : '') + '" data-id="' + esc(it.id) + '">' +
    '<input type="checkbox" class="check-done" style="width:1.2rem;height:1.2rem;accent-color:var(--primary)"' + (it.done ? ' checked' : '') + ' aria-label="Done">' +
    '<div class="grow"><div class="title">' + esc(it.name) + ' <span class="tag">' + esc(it.group || 'General') + '</span></div>' +
    '<div class="sub">' + esc(it.setsReps) + '</div>' + (it.tips ? '<div class="sub">💡 ' + esc(it.tips) + '</div>' : '') + '</div>' +
    '<button class="icon-btn danger" data-act="delete" aria-label="Remove">🗑</button></div>').join('') + '</div>';
}

function renderCatchups() {
  const section = $('catchup-section');
  const suggestion = $('catchup-suggestion');
  const eligible = catchupData.eligible !== false;
  const today = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Dhaka', year: 'numeric', month: '2-digit', day: '2-digit'
  }).format(new Date());
  const items = eligible ? (catchupData.items || []).filter((item) =>
    item.status === 'PENDING' && item.dueDate && item.dueDate <= today ||
    item.status === 'DONE' && item.dueDate === today) : [];

  section.hidden = eligible && !items.length;
  suggestion.hidden = eligible;
  suggestion.textContent = eligible ? '' : catchupData.suggestion;
  $('catchup-plan').innerHTML = items.map((item) =>
    '<div class="row-item catchup-task' + (item.status === 'DONE' ? ' done' : '') + '" data-id="' + esc(item.id) + '">' +
    '<input type="checkbox" class="check-done" style="width:1.2rem;height:1.2rem;accent-color:var(--primary)"' +
    (item.status === 'DONE' ? ' checked' : '') + ' aria-label="Done">' +
    '<div class="grow"><div class="title">Catch-up: ' + esc(item.exercise) + '</div>' +
    '<div class="sub">' + (item.dueDate < today ? 'Still available this week' : 'Moved from ' + esc(item.originalDate)) +
    '</div></div></div>').join('');
}

async function updateWorkoutDone(e) {
  if (!e.target.classList.contains('check-done')) return;
  const id = e.target.closest('.row-item').dataset.id;
  if (await attempt(api.post('/api/workouts/done', { id, done: e.target.checked }))) load();
}

$('plan').addEventListener('change', updateWorkoutDone);
$('catchup-plan').addEventListener('change', updateWorkoutDone);
$('plan').addEventListener('click', async (e) => {
  const btn = e.target.closest('button[data-act="delete"]');
  if (btn && await attempt(api.post('/api/workouts/delete', { id: btn.closest('.row-item').dataset.id }))) load();
});

async function addExercise(ex) {
  const res = await attempt(api.post('/api/workouts/add', { name: ex.name, group: ex.group, setsReps: ex.setsReps, tips: ex.tips }));
  if (res) { toast('Added ' + ex.name); load(); return true; }
  return false;
}

// ---------- Edit weekly split ----------
$('btn-split').addEventListener('click', () => {
  const m = openModal('Edit weekly split');
  m.body.innerHTML = state.dayNames.map((day, i) =>
    '<div class="field"><label>' + esc(day) + '</label><select data-day="' + i + '">' +
    state.splitOptions.map((o) => '<option' + (o === state.split[i] ? ' selected' : '') + '>' + esc(o) + '</option>').join('') + '</select></div>').join('');
  m.foot.innerHTML = '<button class="btn btn-ghost btn-sm" id="cancel">Cancel</button><button class="btn btn-sm" id="save">Save split</button>';
  m.foot.querySelector('#cancel').addEventListener('click', m.close);
  m.foot.querySelector('#save').addEventListener('click', async () => {
    const fields = {};
    m.body.querySelectorAll('select').forEach((s) => { fields['day' + s.dataset.day] = s.value; });
    if (await attempt(api.post('/api/split', fields))) { toast('Weekly split saved'); m.close(); load(); }
  });
});

// ---------- Add exercise (search) ----------
$('btn-add').addEventListener('click', () => {
  const m = openModal('Add exercise');
  m.hideFoot();
  let group = 'All', found = [], timer = null;
  m.body.innerHTML = '<input id="q" placeholder="Search exercises, e.g. squat" style="width:100%;padding:0.7rem;border:1px solid var(--line);border-radius:10px;font-size:1rem" autofocus>' +
    '<div class="chips" id="chips">' + state.filters.map((f) => '<button class="chip' + (f === 'All' ? ' active' : '') + '" data-g="' + f + '">' + f + '</button>').join('') + '</div>' +
    '<div class="small muted" id="source"></div><div id="results" class="rows" style="margin-top:0.6rem"></div>';

  async function search() {
    const q = m.body.querySelector('#q').value.trim();
    const res = await attempt(api.get('/api/exercises/search?q=' + encodeURIComponent(q) + '&group=' + encodeURIComponent(group)));
    if (!res) return;
    found = res.exercises;
    m.body.querySelector('#source').textContent = res.fromApi ? 'Showing results from Free Exercise DB' : 'Showing the built-in exercise list (offline)';
    m.body.querySelector('#results').innerHTML = found.length ? found.map((e, i) =>
      '<div class="row-item"><div class="grow"><div class="title">' + esc(e.name) + '</div><div class="sub">' + esc(e.group) +
      (e.equipment ? ' · ' + esc(e.equipment) : '') + (e.level ? ' · ' + esc(e.level) : '') + ' · ' + esc(e.setsReps) +
      '</div></div><button class="btn btn-soft btn-sm" data-i="' + i + '">Add</button></div>').join('') : '<div class="empty">No exercises found.</div>';
  }
  m.body.querySelector('#q').addEventListener('input', () => { clearTimeout(timer); timer = setTimeout(search, 250); });
  m.body.querySelector('#chips').addEventListener('click', (e) => {
    if (!e.target.dataset.g) return;
    group = e.target.dataset.g;
    m.body.querySelectorAll('.chip').forEach((c) => c.classList.toggle('active', c === e.target));
    search();
  });
  m.body.querySelector('#results').addEventListener('click', async (e) => {
    const b = e.target.closest('button[data-i]');
    if (b) await addExercise(found[Number(b.dataset.i)]);
  });
  search();
});

// ---------- Suggestions ----------
$('btn-suggest').addEventListener('click', async () => {
  const m = openModal('Workout suggestions');
  m.hideFoot();
  m.body.innerHTML = '<div class="empty">Finding ideas for you…</div>';
  const res = await attempt(api.get('/api/suggestions?type=workout'));
  if (!res) { m.close(); return; }
  m.body.innerHTML = '<p class="muted small" style="margin-bottom:0.6rem">Picked for your goal: <b>' + esc(res.goal) + '</b>' +
    (res.todaysSplit ? ' · today is a <b>' + esc(res.todaysSplit) + '</b> day' : '') + '</p><div class="rows">' +
    res.suggestions.map((s, i) => '<div class="row-item"><div class="grow"><div class="title">' + esc(s.title) + '</div><div class="sub">' + esc(s.detail) +
      '</div><div class="sub">💡 ' + esc(s.exercise.tips) + '</div><div class="sub" style="color:var(--primary-dark)">' + esc(s.reason) +
      '</div></div><button class="btn btn-soft btn-sm" data-i="' + i + '">Add</button></div>').join('') + '</div>';
  m.body.addEventListener('click', async (e) => {
    const b = e.target.closest('button[data-i]');
    if (b) await addExercise(res.suggestions[Number(b.dataset.i)].exercise);
  });
});

(async function () {
  const username = await requireLogin();
  if (!username) return;
  renderNav('workout');
  load().catch((e) => toast(e.message, true));
})();
