// Loaded in <head> on every page so the saved light/dark theme is applied before the page paints
// (no white flash). Any button with [data-theme-toggle] switches the theme.
(function () {
  const KEY = 'healthsync-theme';
  const root = document.documentElement;
  let saved = null;
  try { saved = localStorage.getItem(KEY); } catch (e) { /* private mode */ }
  const prefersDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
  root.dataset.theme = saved || (prefersDark ? 'dark' : 'light');

  function syncButtons() {
    const dark = root.dataset.theme === 'dark';
    document.querySelectorAll('[data-theme-toggle]').forEach((btn) => {
      btn.setAttribute('aria-pressed', String(dark));
      btn.title = dark ? 'Switch to light mode' : 'Switch to dark mode';
      const icon = btn.querySelector('i');
      if (icon) icon.className = 'fa-solid ' + (dark ? 'fa-sun' : 'fa-moon');
    });
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.content = dark ? '#120b22' : '#160b2e';
  }

  window.toggleTheme = function () {
    root.dataset.theme = root.dataset.theme === 'dark' ? 'light' : 'dark';
    try { localStorage.setItem(KEY, root.dataset.theme); } catch (e) { /* ignore */ }
    syncButtons();
  };

  document.addEventListener('click', (event) => {
    const btn = event.target instanceof Element ? event.target.closest('[data-theme-toggle]') : null;
    if (btn) window.toggleTheme();
  });
  document.addEventListener('DOMContentLoaded', syncButtons);
  window.syncThemeButtons = syncButtons;
})();
