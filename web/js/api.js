// Talks to the Java backend. Every page uses this one small helper.
const api = {
  async request(path, options = {}) {
    const res = await fetch(path, { credentials: 'same-origin', ...options });
    let data = {};
    try { data = await res.json(); } catch (e) { /* empty body */ }
    if (!res.ok) throw new Error(data.error || 'Something went wrong.');
    return data;
  },

  get(path) {
    return this.request(path);
  },

  post(path, fields = {}) {
    return this.request(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams(fields).toString()
    });
  }
};
