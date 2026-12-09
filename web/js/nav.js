// Draws the top navigation bar (desktop) and the bottom tab bar (phones). Call renderNav('nutrition') on each page.
const NAV_LINKS = [
  ['dashboard', 'Dashboard', 'Home', 'fa-house', '/pages/dashboard.html'],
  ['nutrition', 'Nutrition', 'Food', 'fa-bowl-rice', '/pages/nutrition.html'],
  ['workout', 'Workout', 'Workout', 'fa-dumbbell', '/pages/workout.html'],
  ['sleep', 'Sleep', 'Sleep', 'fa-moon', '/pages/sleep.html'],
  ['progress', 'Progress', 'Progress', 'fa-chart-line', '/pages/progress.html'],
  ['profile', 'Profile', 'Profile', 'fa-user', '/pages/profile.html']
];

function renderNav(active) {
  const nav = document.createElement('nav');
  nav.className = 'topnav';
  nav.setAttribute('aria-label', 'Main navigation');
  nav.innerHTML =
    '<div class="nav-brand-wrap">' +
      '<a class="nav-brand" href="/pages/dashboard.html">' +
        '<span class="nav-logo"><i class="fa-solid fa-heart-pulse" aria-hidden="true"></i></span>' +
        '<span class="nav-wordmark">HealthSync <b>AI</b></span>' +
      '</a>' +
    '</div>' +
    '<div class="nav-links">' +
      NAV_LINKS.map(([id, label, , icon, href]) =>
        '<a class="nav-link' + (id === active ? ' active' : '') + '" href="' + href + '"' + (id === active ? ' aria-current="page"' : '') + '>' +
          '<i class="fa-solid ' + icon + ' nav-ico" aria-hidden="true"></i>' +
          '<span class="nav-txt">' + label + '</span>' +
        '</a>'
      ).join('') +
    '</div>' +
    '<div class="nav-account">' +
      '<button class="theme-toggle" type="button" data-theme-toggle aria-label="Toggle dark mode"><i class="fa-solid fa-moon" aria-hidden="true"></i></button>' +
      '<a class="nav-user-pill' + (active === 'profile' ? ' active' : '') + '" href="/pages/profile.html" title="Your profile">' +
        '<span class="nav-avatar" id="nav-avatar" aria-hidden="true">?</span><span id="nav-username">Member</span></a>' +
      '<button id="logout-btn" class="nav-logout" type="button" aria-label="Log out"><i class="fa-solid fa-arrow-right-from-bracket" aria-hidden="true"></i><span>Logout</span></button>' +
    '</div>';
  const host = document.querySelector('.dash-wrap');
  host.insertBefore(nav, host.firstChild);

  // Phones: a thumb-friendly tab bar fixed to the bottom of the screen.
  const bottom = document.createElement('nav');
  bottom.className = 'bottom-nav';
  bottom.setAttribute('aria-label', 'Main navigation');
  bottom.innerHTML = NAV_LINKS.filter(([id]) => id !== 'profile').map(([id, , short, icon, href]) =>
    '<a class="bn-link' + (id === active ? ' active' : '') + '" href="' + href + '"' + (id === active ? ' aria-current="page"' : '') + '>' +
      '<i class="fa-solid ' + icon + '" aria-hidden="true"></i><span>' + short + '</span></a>'
  ).join('');
  document.body.appendChild(bottom);
  document.body.classList.add('has-bottom-nav');

  document.getElementById('logout-btn').addEventListener('click', logout);
  if (window.syncThemeButtons) window.syncThemeButtons();
  api.get('/api/me')
    .then((me) => {
      const name = me.username || 'Member';
      document.getElementById('nav-username').textContent = name;
      document.getElementById('nav-avatar').textContent = name.charAt(0).toUpperCase();
    })
    .catch(() => {
      document.getElementById('nav-username').textContent = 'Member';
    });
  // The AI Coach page already is a full-size chat, so the floating one would only cover its input.
  if (!window.location.pathname.endsWith('/coach.html')) initChatWidget();
}

function initChatWidget() {
  if (!document.getElementById('chat-widget-css')) {
    const css = document.createElement('link');
    css.id = 'chat-widget-css';
    css.rel = 'stylesheet';
    css.href = '/css/chat-widget.css';
    document.head.appendChild(css);
  }

  if (!document.getElementById('chat-widget-script')) {
    const script = document.createElement('script');
    script.id = 'chat-widget-script';
    script.src = '/js/chat-widget.js';
    script.async = false;
    script.addEventListener('error', () => toast('Could not load the chat widget.', true));
    document.body.appendChild(script);
  }
}
