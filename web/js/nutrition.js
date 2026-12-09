// Nutrition page: calories, macros, meals, water, food search and suggestions.
const $ = (id) => document.getElementById(id);
let state = null;
let ramadanSuggestionFoods = [];
let activeRamadanMeal = 'sehri';

function cap(s) { return s.charAt(0).toUpperCase() + s.slice(1); }

async function load() {
  state = await api.get('/api/nutrition');
  const t = state.totals, g = state.goals, w = state.water;
  const ramadanMode = state.ramadanMode === true;
  const ramadanActive = state.ramadanActive === true;

  $('cal-eaten').textContent = t.calories.toLocaleString();
  $('cal-goal').textContent = g.calories.toLocaleString();
  $('cal-left').textContent = t.caloriesLeft.toLocaleString();
  $('cal-percent').textContent = t.percent + '%';
  $('cal-bar').style.width = t.percent + '%';
  $('cal-bar').parentElement.classList.toggle('over', t.calories > g.calories);
  $('m-carbs').textContent = t.carbs + ' g';
  $('m-protein').textContent = t.protein + ' g';
  $('m-fat').textContent = t.fat + ' g';

  $('ramadan-calorie-split').hidden = !ramadanMode;
  $('ramadan-weight-loss-note').hidden = !ramadanMode || !state.ramadanWeightLossNote;
  if (ramadanMode && state.calorieSplit) {
    const sehri = state.calorieSplit.sehri;
    const iftar = state.calorieSplit.iftar;
    $('sehri-calorie-value').textContent = sehri.eaten.toLocaleString() + ' / ' + sehri.goal.toLocaleString() + ' kcal';
    $('sehri-calorie-bar').style.width = sehri.percent + '%';
    $('iftar-calorie-value').textContent = iftar.eaten.toLocaleString() + ' / ' + iftar.goal.toLocaleString() + ' kcal';
    $('iftar-calorie-bar').style.width = iftar.percent + '%';
  }

  $('water-cups').textContent = w.cups;
  $('water-goal').textContent = fmt1(w.goalCups);
  $('water-percent').textContent = w.percent + '%';
  $('water-bar').style.width = w.percent + '%';
  $('water-left').textContent = w.cupsRemaining <= 0 ? 'Daily water goal reached! 🎉' : fmt1(w.cupsRemaining) + ' cups to go';

  $('all-day-water').hidden = ramadanActive;
  $('ramadan-water').hidden = !ramadanActive;
  $('btn-suggest').style.display = ramadanMode ? 'none' : '';
  $('ramadan-suggestions').hidden = !ramadanMode;
  if (ramadanActive) await loadRamadanWater();

  renderMeals();
}

function renderMeals() {
  const box = $('meals');
  if (!state.meals.length) {
    box.innerHTML = '<div class="empty">No meals logged yet. Add a food or explore suggestions to get started.</div>';
    return;
  }
  const mealTypes = [...state.mealTypes];
  for (const meal of state.meals) {
    if (!mealTypes.includes(meal.mealType)) mealTypes.push(meal.mealType);
  }
  let html = '';
  for (const type of mealTypes) {
    const list = state.meals.filter((m) => m.mealType === type);
    if (!list.length) continue;
    html += '<div class="group-title">' + cap(type) + '</div><div class="rows">';
    for (const m of list) {
      html += '<div class="row-item" data-id="' + esc(m.id) + '">' +
        (m.imageUrl ? '<img class="thumb" src="' + esc(m.imageUrl) + '" alt="" loading="lazy">' : '') +
        '<div class="grow"><div class="title">' + esc(m.name) + '</div>' +
        '<div class="sub">' + esc(m.servingLabel) + ' · ' + nutrientLine(m.totalKcal, m.totalCarbs, m.totalProtein, m.totalFat) + '</div></div>' +
        '<div class="stepper"><button data-act="minus" aria-label="Fewer servings">−</button><span class="val">' + fmt1(m.servings) +
        '</span><button data-act="plus" aria-label="More servings">+</button></div>' +
        '<button class="icon-btn danger" data-act="delete" aria-label="Delete">🗑</button></div>';
    }
    html += '</div>';
  }
  box.innerHTML = html;
}

async function loadRamadanWater() {
  const data = await api.get('/api/ramadan/water');
  if (!data.active) return;
  const box = $('ramadan-water-slots');
  box.innerHTML = data.slots.map((slot) => {
    let cups = '';
    for (let i = 0; i < slot.target; i++) {
      cups += '<span class="ramadan-water-cup' + (i < slot.done ? ' is-done' : '') + '" aria-hidden="true">🥤</span>';
    }
    return '<div class="ramadan-water-slot">' +
      '<div class="ramadan-water-slot-head"><b>' + esc(slot.label) + '</b><span>' +
      slot.done + ' / ' + slot.target + ' cups</span></div>' +
      '<div class="ramadan-water-icons" aria-label="' + slot.done + ' of ' + slot.target + ' cups">' + cups + '</div>' +
      '<button class="btn btn-soft btn-sm" type="button" data-water-slot="' + esc(slot.slot) +
      '" aria-label="Add one cup to ' + esc(slot.label) + '">+1 cup 💧</button></div>';
  }).join('');
  $('ramadan-water-total').textContent = data.doneCups + ' cups logged in Ramadan slots · daily target ' +
    data.goalCups + ' cups';
}

async function loadWaterBonusSuggestion() {
  const data = await api.get('/api/catchups');
  const bonus = Number(data.waterBonusCups) || 0;
  const line = $('water-bonus-suggestion');
  line.hidden = bonus <= 0;
  line.textContent = bonus ? '+' + bonus + ' cup' + (bonus === 1 ? '' : 's') + ' suggested today' : '';
}

$('meals').addEventListener('click', async (e) => {
  const btn = e.target.closest('button[data-act]');
  if (!btn) return;
  const id = btn.closest('.row-item').dataset.id;
  const meal = state.meals.find((m) => m.id === id);
  if (btn.dataset.act === 'delete') {
    if (await attempt(api.post('/api/meals/delete', { id }))) load();
  } else {
    const next = meal.servings + (btn.dataset.act === 'plus' ? 0.5 : -0.5);
    if (next <= 0) { toast('Use the delete button to remove a meal.', true); return; }
    if (await attempt(api.post('/api/meals/servings', { id, servings: next }))) load();
  }
});

$('cup-add').addEventListener('click', async () => { if (await attempt(api.post('/api/water/add'))) load(); });
$('cup-remove').addEventListener('click', async () => { if (await attempt(api.post('/api/water/remove'))) load(); });

// ---------- Add food (search + custom) ----------
function mealTypeSelect(id) {
  const hour = new Date().getHours();
  const guess = state.ramadanMode ? 'sehri' : hour < 11 ? 'breakfast' : hour < 15 ? 'lunch' : hour < 21 ? 'dinner' : 'snack';
  return '<select id="' + id + '">' + state.mealTypes.map((t) => '<option value="' + t + '"' + (t === guess ? ' selected' : '') + '>' + cap(t) + '</option>').join('') + '</select>';
}

async function addFood(food, mealType) {
  const res = await attempt(api.post('/api/meals/add', {
    mealType, name: food.name, servings: 1, kcal: food.kcal, protein: food.protein, carbs: food.carbs, fat: food.fat,
    servingLabel: food.servingLabel, imageUrl: food.imageUrl || ''
  }));
  if (res) { toast('Added ' + food.name); load(); return true; }
  return false;
}

function openAddFood() {
  const m = openModal('Add food');
  m.hideFoot();
  m.body.innerHTML =
    '<div class="seg" id="tabs"><button class="active" data-tab="search">Search</button><button data-tab="custom">Custom food</button></div>' +
    '<div class="field" style="margin-top:0.9rem"><label for="meal-type">Add to</label>' + mealTypeSelect('meal-type') + '</div>' +
    '<div id="tab-search"><form id="search-form" style="display:flex;gap:0.5rem"><input id="q" placeholder="Search foods, e.g. bhat or dal" style="flex:1;padding:0.7rem;border:1px solid var(--line);border-radius:10px;font-size:1rem" autofocus>' +
    '<button class="btn btn-sm" type="submit">Search</button></form><p class="muted small" style="margin-top:0.4rem">Searches Bangladeshi and built-in foods first, then Open Food Facts when online.</p>' +
    '<div id="results" class="rows" style="margin-top:0.8rem"></div></div>' +
    '<form id="tab-custom" style="display:none">' +
    '<div class="field"><label>Food name</label><input id="c-name" required maxlength="80"></div>' +
    '<div class="field-row"><div class="field"><label>Servings</label><input id="c-servings" type="number" min="0.1" step="0.1" value="1"></div>' +
    '<div class="field"><label>Serving size (optional)</label><input id="c-label" placeholder="e.g. 1 bowl"></div></div>' +
    '<div class="field-row"><div class="field"><label>Calories (per serving)</label><input id="c-kcal" type="number" min="0" required></div>' +
    '<div class="field"><label>Protein (g)</label><input id="c-protein" type="number" min="0" step="0.1" value="0"></div></div>' +
    '<div class="field-row"><div class="field"><label>Carbs (g)</label><input id="c-carbs" type="number" min="0" step="0.1" value="0"></div>' +
    '<div class="field"><label>Fat (g)</label><input id="c-fat" type="number" min="0" step="0.1" value="0"></div></div>' +
    '<button class="btn btn-block" type="submit">Add to my meals</button></form>';

  m.body.querySelector('#tabs').addEventListener('click', (e) => {
    const tab = e.target.dataset.tab;
    if (!tab) return;
    m.body.querySelectorAll('#tabs button').forEach((b) => b.classList.toggle('active', b === e.target));
    m.body.querySelector('#tab-search').style.display = tab === 'search' ? 'block' : 'none';
    m.body.querySelector('#tab-custom').style.display = tab === 'custom' ? 'block' : 'none';
  });

  let found = [];
  m.body.querySelector('#search-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const q = m.body.querySelector('#q').value.trim();
    const box = m.body.querySelector('#results');
    if (!q) return;
    box.innerHTML = '<div class="empty">Searching…</div>';
    const res = await attempt(api.get('/api/foods/search?q=' + encodeURIComponent(q)));
    if (!res) { box.innerHTML = ''; return; }
    found = res.foods;
    let html = res.notice ? '<div class="alert alert-info show">' + esc(res.notice) + '</div>' : '';
    html += found.length ? '' : '<div class="empty">No foods found. Try another word or add a custom food.</div>';
    found.forEach((f, i) => {
      const badge = f.source === 'desi'
        ? ' <span class="food-source-badge desi" aria-label="Bangladeshi food" title="Bangladeshi food">BD</span>'
        : f.source === 'off'
          ? ' <span class="food-source-badge off" aria-label="Open Food Facts" title="Open Food Facts">🌐</span>' : '';
      const bangla = f.banglaName
        ? '<div class="sub food-bangla" lang="bn">' + esc(f.banglaName) + '</div>' : '';
      html += '<div class="row-item">' + (f.imageUrl ? '<img class="thumb" src="' + esc(f.imageUrl) + '" alt="" loading="lazy">' : '') +
        '<div class="grow"><div class="title">' + esc(f.name) + badge + '</div>' + bangla +
        '<div class="sub">' + (f.brand ? esc(f.brand) + ' · ' : '') + esc(f.servingLabel) +
        ' · ' + nutrientLine(f.kcal, f.carbs, f.protein, f.fat) + '</div></div><button class="btn btn-soft btn-sm" data-i="' + i + '">Add</button></div>';
    });
    box.innerHTML = html;
  });
  m.body.querySelector('#results').addEventListener('click', async (e) => {
    const b = e.target.closest('button[data-i]');
    if (b && await addFood(found[Number(b.dataset.i)], m.body.querySelector('#meal-type').value)) m.close();
  });

  m.body.querySelector('#tab-custom').addEventListener('submit', async (e) => {
    e.preventDefault();
    const v = (id) => m.body.querySelector(id).value;
    const res = await attempt(api.post('/api/meals/add', {
      mealType: v('#meal-type'), name: v('#c-name'), servings: v('#c-servings'), servingLabel: v('#c-label'),
      kcal: v('#c-kcal'), protein: v('#c-protein'), carbs: v('#c-carbs'), fat: v('#c-fat')
    }));
    if (res) { toast('Meal added'); load(); m.close(); }
  });
}

// ---------- Suggestions ----------
async function openSuggestions() {
  const m = openModal('Food suggestions');
  m.hideFoot();
  m.body.innerHTML = '<div class="field"><label for="s-type">Suggestions for</label>' + mealTypeSelect('s-type') + '</div>' +
    '<p class="muted small" style="margin-bottom:0.6rem">Picked for your goal and daily calorie target.</p>' +
    '<div id="suggestion-results" class="rows"><div class="empty">Finding ideas for you…</div></div>';
  const mealType = m.body.querySelector('#s-type');
  const box = m.body.querySelector('#suggestion-results');
  let suggestions = [];

  async function refreshSuggestions() {
    box.innerHTML = '<div class="empty">Finding ideas for you…</div>';
    const res = await attempt(api.get('/api/suggestions?type=food&mealType=' + encodeURIComponent(mealType.value)));
    if (!res) { box.innerHTML = ''; return; }
    suggestions = res.suggestions;
    let html = '<div class="muted small">Picked for your goal: <b>' + esc(res.goal) + '</b> and your ' +
      state.goals.calories.toLocaleString() + ' kcal target.</div>';
    if (!suggestions.length) html += '<div class="empty">No foods matched this meal type. Try another meal or search.</div>';
    suggestions.forEach((suggestion, i) => {
      html += '<div class="row-item"><div class="grow"><div class="title">' + esc(suggestion.title) + '</div><div class="sub">' +
        esc(suggestion.detail) + '</div><div class="sub" style="color:var(--primary-dark)">' + esc(suggestion.reason) +
        '</div></div><button class="btn btn-soft btn-sm" data-i="' + i + '">Add</button></div>';
    });
    box.innerHTML = html;
  }

  mealType.addEventListener('change', refreshSuggestions);
  box.addEventListener('click', async (e) => {
    const b = e.target.closest('button[data-i]');
    if (b && await addFood(suggestions[Number(b.dataset.i)].food, mealType.value)) m.close();
  });
  await refreshSuggestions();
}

async function loadRamadanSuggestions(meal) {
  activeRamadanMeal = meal;
  const tabs = $('ramadan-suggestion-tabs');
  tabs.querySelectorAll('button').forEach((button) => {
    button.classList.toggle('active', button.dataset.meal === meal);
  });
  const box = $('ramadan-suggestion-results');
  box.innerHTML = '<div class="empty">Finding ' + cap(meal) + ' ideas…</div>';
  const result = await attempt(api.get('/api/ramadan/suggestions?meal=' + encodeURIComponent(meal)));
  if (!result) { box.innerHTML = ''; return; }
  ramadanSuggestionFoods = result.foods;
  if (!ramadanSuggestionFoods.length) {
    box.innerHTML = '<div class="empty">No tagged foods for this meal yet. Try another meal type.</div>';
    return;
  }
  box.innerHTML = ramadanSuggestionFoods.map((food, index) =>
    '<div class="row-item"><div class="grow"><div class="title">' + esc(food.name) + '</div>' +
    (food.banglaName ? '<div class="sub food-bangla" lang="bn">' + esc(food.banglaName) + '</div>' : '') +
    '<div class="sub">' + esc(food.servingLabel) + ' · ' + nutrientLine(food.kcal, food.carbs, food.protein, food.fat) +
    ' · per serving</div></div><button class="btn btn-soft btn-sm" type="button" data-ramadan-food="' +
    index + '">Add</button></div>').join('');
}

$('ramadan-water-slots').addEventListener('click', async (event) => {
  const button = event.target.closest('button[data-water-slot]');
  if (!button) return;
  if (await attempt(api.post('/api/ramadan/water', { slot: button.dataset.waterSlot }))) {
    await load();
  }
});

$('ramadan-suggestion-tabs').addEventListener('click', (event) => {
  const button = event.target.closest('button[data-meal]');
  if (button && button.dataset.meal !== activeRamadanMeal) loadRamadanSuggestions(button.dataset.meal);
});

$('ramadan-suggestion-results').addEventListener('click', async (event) => {
  const button = event.target.closest('button[data-ramadan-food]');
  if (!button) return;
  const food = ramadanSuggestionFoods[Number(button.dataset.ramadanFood)];
  if (food) await addFood(food, activeRamadanMeal);
});

(async function () {
  const username = await requireLogin();
  if (!username) return;
  renderNav('nutrition');
  await load().catch((e) => toast(e.message, true));
  loadWaterBonusSuggestion().catch((e) => console.error('Could not load water suggestion.', e));
  if (state && state.ramadanMode) loadRamadanSuggestions('sehri');
  $('btn-add').addEventListener('click', openAddFood);
  $('btn-suggest').addEventListener('click', openSuggestions);
})();
