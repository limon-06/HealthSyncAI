// Profile page: loads the profile, saves it, and shows the calculated goals.
const $ = (id) => document.getElementById(id);
const setup = new URLSearchParams(location.search).get('setup') === '1';

function fillSelect(select, options, value) {
  select.innerHTML = options.map((o) => '<option value="' + esc(o) + '"' + (o === value ? ' selected' : '') + '>' + esc(o) + '</option>').join('');
}

function showGoals(goals) {
  $('goal-cal').textContent = goals.calories.toLocaleString() + ' kcal';
  $('goal-water').textContent = fmt1(goals.waterCups) + ' cups (' + goals.waterLitres.toFixed(2) + ' L)';
  $('goal-sleep').textContent = goals.sleepSuggestion;
  $('goal-note').textContent = goals.usingDefaults ? 'Default goals are shown until you save your profile.' : 'Calculated from your profile.';
}

window.refreshProfileGoals = async function () {
  const data = await api.get('/api/profile');
  showGoals(data.goals);
};

function updateFemaleBox() {
  const female = $('gender').value === 'Female';
  $('female-box').style.display = female ? 'block' : 'none';
  if (!female) { $('pregnant').checked = false; $('breastfeeding').checked = false; }
}

function updateRamadanSafety() {
  const highRisk = $('pregnant').checked || $('breastfeeding').checked;
  const required = $('ramadan-enabled').checked || highRisk;
  $('ramadan-safety-box').hidden = !required;
  $('ramadan-confirmed').required = required;
  $('ramadan-health-note').hidden = !highRisk;
  $('ramadan-start').required = $('ramadan-enabled').checked;
  $('ramadan-sehri').required = $('ramadan-enabled').checked;
  $('ramadan-iftar').required = $('ramadan-enabled').checked;
}

(async function () {
  const username = await requireLogin();
  if (!username) return;
  renderNav('profile');
  $('profile-logout-btn').addEventListener('click', logout);
  if (setup) {
    $('page-title').textContent = 'Welcome! Tell us about you';
    $('page-sub').textContent = 'This takes a minute and lets us calculate goals that fit you.';
  }

  const data = await api.get('/api/profile');
  const p = data.profile;
  $('name').value = p.name;
  $('age').value = p.age;
  $('heightCm').value = p.heightCm;
  $('weightKg').value = p.weightKg;
  fillSelect($('gender'), data.genders, p.gender);
  fillSelect($('activityLevel'), data.activityLevels, p.activityLevel);
  fillSelect($('goal'), data.goalOptions, p.goal);
  $('pregnant').checked = p.pregnant;
  $('breastfeeding').checked = p.breastfeeding;
  updateFemaleBox();
  showGoals(data.goals);
  $('gender').addEventListener('change', () => {
    updateFemaleBox();
    updateRamadanSafety();
  });
  $('pregnant').addEventListener('change', updateRamadanSafety);
  $('breastfeeding').addEventListener('change', updateRamadanSafety);

  const ramadan = await api.get('/api/ramadan');
  $('ramadan-enabled').checked = ramadan.settings.enabled;
  $('ramadan-start').value = ramadan.settings.startDate;
  $('ramadan-sehri').value = ramadan.settings.sehriTime;
  $('ramadan-iftar').value = ramadan.settings.iftarTime;
  $('ramadan-confirmed').checked = ramadan.settings.confirmedSafety;
  $('ramadan-enabled').addEventListener('change', updateRamadanSafety);
  updateRamadanSafety();

  $('profile-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const button = event.target.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
      const res = await api.post('/api/profile', {
        name: $('name').value.trim(), age: $('age').value, gender: $('gender').value,
        heightCm: $('heightCm').value, weightKg: $('weightKg').value,
        activityLevel: $('activityLevel').value, goal: $('goal').value,
        pregnant: $('pregnant').checked, breastfeeding: $('breastfeeding').checked
      });
      showGoals(res.goals);
      showMessage($('message'), 'Profile saved!', 'success');
      if (setup) setTimeout(() => { window.location.href = '/pages/dashboard.html'; }, 900);
    } catch (e) {
      showMessage($('message'), e.message);
    }
    button.disabled = false;
  });

  $('ramadan-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const enabled = $('ramadan-enabled').checked;
    const highRisk = $('pregnant').checked || $('breastfeeding').checked;
    if (enabled && (!$('ramadan-start').value || !$('ramadan-sehri').value || !$('ramadan-iftar').value)) {
      showMessage($('ramadan-message'), 'Choose a start date and both times.');
      return;
    }
    if (enabled && $('ramadan-iftar').value <= $('ramadan-sehri').value) {
      showMessage($('ramadan-message'), 'Iftar time must be after Sehri time.');
      return;
    }
    if ((enabled || highRisk) && !$('ramadan-confirmed').checked) {
      showMessage($('ramadan-message'), 'Please confirm the Ramadan safety information.');
      return;
    }

    const button = event.target.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
      await api.post('/api/ramadan', {
        enabled: enabled,
        startDate: $('ramadan-start').value,
        sehriTime: $('ramadan-sehri').value,
        iftarTime: $('ramadan-iftar').value,
        confirmedSafety: $('ramadan-confirmed').checked
      });
      showMessage($('ramadan-message'), 'Ramadan settings saved.', 'success');
    } catch (e) {
      showMessage($('ramadan-message'), e.message);
    } finally {
      button.disabled = false;
    }
  });
})();
