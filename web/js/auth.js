// Handles the login and sign-up forms, plus the live chat demo on the left panel.
const form = document.getElementById('auth-form');
const message = document.getElementById('message');
const isSignup = form.dataset.mode === 'signup';
const USERNAME_RULE = /^[a-z0-9_]{3,20}$/;

// ---------- show / hide password ----------
form.querySelectorAll('[data-toggle-password]').forEach((button) => {
  button.closest('.ff')?.classList.add('has-toggle');
  button.addEventListener('click', () => {
    const input = form.elements.namedItem(button.dataset.togglePassword);
    const visible = input.type === 'password';
    input.type = visible ? 'text' : 'password';
    button.textContent = visible ? 'Hide' : 'Show';
    button.setAttribute('aria-label', (visible ? 'Hide ' : 'Show ') + input.labels[0].textContent.toLowerCase());
    button.setAttribute('aria-pressed', String(visible));
    input.focus();
  });
});

// ---------- Caps Lock warning ----------
const capsWarning = document.getElementById('caps-warning');
form.querySelectorAll('input[type="password"]').forEach((input) => {
  input.addEventListener('keyup', (e) => {
    if (capsWarning && e.getModifierState) capsWarning.hidden = !e.getModifierState('CapsLock');
  });
});

// ---------- live checks (sign-up only) ----------
function setValid(input, ok) {
  const field = input.closest('.ff');
  field.classList.toggle('valid', ok === true);
  field.classList.toggle('invalid', ok === false);
}

// 0-4: length, mixed case, digits, symbols
function passwordScore(pw) {
  if (pw.length < 6) return pw.length ? 1 : 0;
  let score = 1;
  if (pw.length >= 10) score++;
  if (/[a-z]/.test(pw) && /[A-Z]/.test(pw)) score++;
  if (/\d/.test(pw) && /[^A-Za-z0-9]/.test(pw)) score++;
  else if (/\d/.test(pw) || /[^A-Za-z0-9]/.test(pw)) score += 0.5;
  return Math.min(4, Math.floor(score));
}

if (isSignup) {
  const user = form.username;
  const hint = document.getElementById('username-hint');
  const meter = form.querySelector('.strength');
  const strengthLabel = document.getElementById('strength-label');
  const labels = ['At least 6 characters', 'Too short', 'Okay', 'Strong', 'Very strong 💪'];

  user.addEventListener('input', () => {
    user.value = user.value.toLowerCase();
    const v = user.value.trim();
    if (!v) { setValid(user, null); hint.textContent = '3–20 characters: small letters, numbers or _'; hint.classList.remove('bad'); return; }
    const ok = USERNAME_RULE.test(v);
    setValid(user, ok);
    hint.classList.toggle('bad', !ok);
    hint.textContent = ok ? 'Looks good!' : (v.length < 3 ? 'A little longer, please (3+ characters)' : 'Only small letters, numbers and _ are allowed');
  });

  const checkConfirm = () => {
    if (!form.confirm.value) { setValid(form.confirm, null); return; }
    setValid(form.confirm, form.confirm.value === form.password.value);
  };
  form.password.addEventListener('input', () => {
    const level = passwordScore(form.password.value);
    meter.dataset.level = String(level);
    strengthLabel.textContent = labels[level];
    strengthLabel.classList.toggle('bad', level === 1);
    checkConfirm();
  });
  form.confirm.addEventListener('input', checkConfirm);
}

// ---------- submit ----------
form.addEventListener('submit', async (event) => {
  event.preventDefault();
  const button = form.querySelector('button[type="submit"]');
  const username = form.username.value.trim().toLowerCase();
  const password = form.password.value;

  if (!username || !password) { showMessage(message, 'Please enter your username and password.'); return; }
  if (isSignup) {
    if (!USERNAME_RULE.test(username)) { showMessage(message, 'Username must be 3-20 small letters, numbers or underscores.'); return; }
    if (password.length < 6) { showMessage(message, 'Password must be at least 6 characters.'); return; }
    if (password !== form.confirm.value) { showMessage(message, 'Passwords do not match.'); return; }
  }

  message.className = 'alert';
  button.disabled = true;
  button.classList.add('loading');
  try {
    const res = await api.post(isSignup ? '/api/signup' : '/api/login', { username, password });
    // New users fill in their profile first, so goals can be calculated for them.
    window.location.href = res.profileComplete ? '/pages/dashboard.html' : '/pages/profile.html?setup=1';
  } catch (e) {
    showMessage(message, e.message);
    form.classList.remove('shake');
    void form.offsetWidth;
    form.classList.add('shake');
    button.disabled = false;
    button.classList.remove('loading');
  }
});

// ---------- the live Banglish chat demo ----------
(function demo() {
  const userBubble = document.getElementById('demo-user');
  const replies = document.getElementById('demo-replies');
  if (!userBubble || !replies) return;
  const script = [
    { say: '2 plate bhat ar dal khailam 🍛', got: [['🍚', 'Rice', '2 plates'], ['🥣', 'Dal', '1 bowl']] },
    { say: '3 glass pani khaisi', got: [['💧', 'Water', '+3 cups']] },
    { say: 'ajke 20 ta pushup dilam', got: [['💪', 'Push-up', '20 reps']] },
    { say: 'kal rate 7 ghonta ghumaisi', got: [['😴', 'Sleep', '7 hours']] },
    { say: 'ami 2 ta dim khailam', got: [['🥚', 'Egg', '2 pieces']] }
  ];
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  let i = 0;
  const wait = (ms) => new Promise((r) => setTimeout(r, ms));

  async function play() {
    for (;;) {
      const step = script[i++ % script.length];
      replies.replaceChildren();
      userBubble.textContent = '';
      userBubble.classList.add('typing');
      if (reduced) userBubble.textContent = step.say;
      else for (const ch of step.say) { userBubble.textContent += ch; await wait(45); }
      userBubble.classList.remove('typing');
      await wait(450);
      for (const [emoji, name, amount] of step.got) {
        const chip = document.createElement('div');
        chip.className = 'demo-chip';
        chip.innerHTML = '<span>' + emoji + '</span> Logged ' + esc(name) + ' <small>· ' + esc(amount) + '</small> <span style="color:#16a34a">✓</span>';
        replies.appendChild(chip);
        await wait(380);
      }
      await wait(2600);
    }
  }
  play();
})();
