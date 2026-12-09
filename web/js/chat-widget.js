// Floating HealthSync AI chat widget used on logged-in pages.
(() => {
  if (document.getElementById('healthsync-chat-widget')) return;

  const stateKey = 'healthsync-chat-open';
  const wrapper = document.createElement('div');
  wrapper.id = 'healthsync-chat-widget';
  wrapper.className = 'hs-chat-widget';
  wrapper.innerHTML = `
    <button class="hs-chat-launcher" type="button" aria-label="Open chat"
            aria-controls="hs-chat-panel" aria-expanded="false">
      <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
        <path d="M20 11.5a7.5 7.5 0 0 1-7.5 7.5H6l-3 2v-5.5A7.5 7.5 0 1 1 20 11.5Z"
              fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"></path>
        <path d="M8 11.5h.01M12 11.5h.01M16 11.5h.01"
              stroke="currentColor" stroke-width="2.5" stroke-linecap="round"></path>
      </svg>
      <span class="hs-chat-unread" aria-hidden="true" hidden></span>
    </button>
    <section class="hs-chat-panel" id="hs-chat-panel" role="dialog"
             aria-labelledby="hs-chat-title" hidden>
      <header class="hs-chat-header">
        <div class="hs-chat-heading">
          <h2 id="hs-chat-title">HealthSync AI</h2>
          <p class="hs-chat-subtitle">Built-in coach</p>
        </div>
        <div class="hs-chat-header-actions">
          <button class="hs-chat-clear" type="button">Clear chat</button>
          <button class="hs-chat-close" type="button" aria-label="Close chat">×</button>
        </div>
      </header>
      <div class="hs-chat-status" aria-live="polite">Ask about food, water, workouts, sleep or goals.</div>
      <div class="hs-chat-messages chat-log" aria-label="Chat messages" aria-live="polite"></div>
      <div class="hs-chat-quick chat-quick">
        <button class="chip" type="button" data-question="What should I eat?">What should I eat?</button>
        <button class="chip" type="button" data-question="Suggest a workout for today.">Workout for today</button>
        <button class="chip" type="button" data-question="How was my last 7 days?">How was my week?</button>
        <button class="chip" type="button" data-question="Am I drinking enough water?">Water check</button>
      </div>
      <form class="chat-form hs-chat-form" autocomplete="off">
        <input class="hs-chat-input" type="text" maxlength="500" placeholder="Type or speak… (English / বাংলা / Banglish)" aria-label="Your message" required>
        <button class="hs-chat-lang" type="button" hidden aria-label="Voice language"></button>
        <button class="hs-chat-mic" type="button" hidden aria-label="Speak your message" aria-pressed="false">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 15a3 3 0 0 0 3-3V6a3 3 0 0 0-6 0v6a3 3 0 0 0 3 3Zm5-3a5 5 0 0 1-10 0M12 17v4M8 21h8" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>
        </button>
        <button class="btn hs-chat-send" type="submit">Send</button>
      </form>
      <p class="hs-chat-disclaimer">Goals are your own choice, not medical advice.</p>
    </section>
  `;
  document.body.appendChild(wrapper);

  const launcher = wrapper.querySelector('.hs-chat-launcher');
  const panel = wrapper.querySelector('.hs-chat-panel');
  const closeButton = wrapper.querySelector('.hs-chat-close');
  const clearButton = wrapper.querySelector('.hs-chat-clear');
  const status = wrapper.querySelector('.hs-chat-status');
  const messages = wrapper.querySelector('.hs-chat-messages');
  const quickQuestions = wrapper.querySelector('.hs-chat-quick');
  const form = wrapper.querySelector('.hs-chat-form');
  const input = wrapper.querySelector('.hs-chat-input');
  const sendButton = wrapper.querySelector('.hs-chat-send');
  const unreadDot = wrapper.querySelector('.hs-chat-unread');
  const micButton = wrapper.querySelector('.hs-chat-mic');
  const langButton = wrapper.querySelector('.hs-chat-lang');

  let panelOpen = false;
  let historyLoaded = false;
  let historyPromise = null;
  let historyGeneration = 0;
  let currentUsername = '';
  let isSending = false;
  let ramadanChipLoaded = false;
  let ramadanChipPromise = null;
  const recentActionBatches = new Map();
  const recentActionLifetime = 5 * 60 * 1000;

  function rememberState(open) {
    sessionStorage.setItem(stateKey, open ? 'open' : 'closed');
  }

  function setStatus() {
    status.textContent = 'Ask about food, water, workouts, sleep or goals.';
  }

  function resetChatMemory(username = '') {
    historyGeneration++;
    currentUsername = username;
    historyLoaded = false;
    historyPromise = null;
    messages.replaceChildren();
    input.value = '';
    unreadDot.hidden = true;
    setStatus();
  }

  function getRecentActionBatch(username) {
    const batch = recentActionBatches.get(username);
    if (!batch || Date.now() - batch.timestamp >= recentActionLifetime) {
      recentActionBatches.delete(username);
      return null;
    }
    return batch;
  }

  function formatReply(text) {
    return esc(text)
      .replace(/\*\*(.+?)\*\*/g, '<b>$1</b>')
      .replace(/^\s*[*•-]\s+/gm, '• ')
      .replace(/\n/g, '<br>');
  }

  function addBubble(role, text, source, typing) {
    const bubble = document.createElement('div');
    const isUser = role === 'user';
    bubble.className = 'bubble ' + (isUser ? 'user' : 'model') + (typing ? ' typing' : '');
    bubble.innerHTML = isUser ? esc(text) : formatReply(text);
    if (!isUser && source) {
      const sourceLabel = document.createElement('span');
      sourceLabel.className = 'src';
      sourceLabel.textContent = 'Built-in coach';
      bubble.appendChild(sourceLabel);
    }
    messages.appendChild(bubble);
    messages.scrollTop = messages.scrollHeight;
    return bubble;
  }

  function showWelcome() {
    addBubble('model', "Hi! I'm HealthSync AI. Ask me about food, workouts, sleep or water.");
  }

  function sleepBedTime(hours) {
    const wakeMinutes = 7 * 60;
    const bedMinutes = (wakeMinutes - Math.round(Number(hours) * 60) + 24 * 60) % (24 * 60);
    return String(Math.floor(bedMinutes / 60)).padStart(2, '0') + ':' +
      String(bedMinutes % 60).padStart(2, '0');
  }

  function describeAction(action) {
    if (action.type === 'food') {
      return action.name + (action.quantity ? ' x' + action.quantity : '');
    }
    if (action.type === 'water') {
      return action.glasses + (action.glasses === 1 ? ' glass of water' : ' glasses of water');
    }
    if (action.type === 'workout') {
      const measure = action.measure || 'reps';
      const value = measure === 'minutes' ? action.minutes + ' min'
        : measure === 'km' ? action.distance + ' km'
          : action.reps + ' reps';
      return action.name + ' (' + value + ')';
    }
    if (action.type === 'sleep') {
      return action.hours + ' hours of sleep';
    }
    if (action.type === 'goal') {
      return action.goalType + ' goal';
    }
    if (action.type === 'food_taught') {
      return action.name;
    }
    return '';
  }

  async function refreshCurrentPage() {
    const path = window.location.pathname.toLowerCase();
    if (path.endsWith('/dashboard.html') && typeof window.loadDashboard === 'function') {
      await window.loadDashboard();
      if (typeof window.loadStreak === 'function') await window.loadStreak().catch(() => {});
    } else if (/\/(nutrition|workout|sleep)\.html$/.test(path) && typeof window.load === 'function') {
      await window.load();
    } else if (path.endsWith('/progress.html') && typeof window.refreshProgressData === 'function') {
      await window.refreshProgressData();
    } else if (path.endsWith('/profile.html') && typeof window.refreshProfileGoals === 'function') {
      await window.refreshProfileGoals();
    }
  }

  async function saveAction(action) {
    if (action.type === 'food') {
      const result = await api.post('/api/meals/add', {
        mealType: action.mealType || 'snack',
        name: action.name,
        servings: 1,
        servingLabel: action.quantity || '1 serving',
        kcal: action.calories,
        carbs: action.carbs,
        protein: action.protein,
        fat: action.fat
      });
      const id = result.meal && result.meal.id;
      return {
        label: describeAction(action),
        undo: id ? () => api.post('/api/meals/delete', { id }) : null
      };
    }
    if (action.type === 'water') {
      // The water API stores a daily total, so undo removes the same number of cups.
      let added = 0;
      for (let i = 0; i < action.glasses; i++) {
        try {
          await api.post('/api/water/add');
          added++;
        } catch (e) {
          if (added === 0) throw e;
          return {
            label: added + ' of ' + action.glasses + ' glasses of water',
            undo: waterUndo(added),
            warning: 'Could not add the remaining water: ' + e.message
          };
        }
      }
      return { label: describeAction(action), undo: waterUndo(added) };
    }
    if (action.type === 'workout') {
      // Reuse the existing free-form setsReps field for the activity's measured amount.
      const measure = action.measure || 'reps';
      const setsReps = measure === 'minutes' ? action.minutes + ' min'
        : measure === 'km' ? action.distance + ' km'
          : '1x' + action.reps;
      const result = await api.post('/api/workouts/add', {
        name: action.name,
        setsReps
      });
      const id = result.item && result.item.id;
      let warning = '';
      if (id) {
        try {
          await api.post('/api/workouts/done', { id, done: true });
        } catch (e) {
          warning = 'The workout was added but could not be marked complete: ' + e.message;
        }
      }
      return {
        label: describeAction(action),
        undo: id ? () => api.post('/api/workouts/delete', { id }) : null,
        warning
      };
    }
    if (action.type === 'sleep') {
      // The sleep endpoint needs times and quality; use the agreed 07:00 wake and quality 3.
      const result = await api.post('/api/sleep/log', {
        bedTime: sleepBedTime(action.hours),
        wakeTime: '07:00',
        quality: 3
      });
      const id = result.id;
      return {
        label: describeAction(action),
        undo: id ? () => api.post('/api/sleep/delete', { id }) : null
      };
    }
    if (action.type === 'goal') {
      const result = await api.post('/api/goals/update', {
        goalType: action.goalType,
        value: action.value
      });
      const labels = {
        calories: ['Calorie', 'kcal'],
        waterCups: ['Water', 'cups'],
        sleepHours: ['Sleep', 'hours'],
        workoutMinutes: ['Workout', 'minutes']
      };
      const label = labels[action.goalType] || ['Goal', ''];
      const previous = result.previousValue;
      const undoValue = result.previousOverride;
      return {
        label: label[0] + ' goal updated: ' + previous + ' → ' + action.value + (label[1] ? ' ' + label[1] : ''),
        message: 'Goal updated: ' + label[0] + ' ' + previous + ' → ' + action.value + (label[1] ? ' ' + label[1] : ''),
        undo: () => api.post('/api/goals/update', undoValue == null
          ? { goalType: action.goalType, clear: true }
          : { goalType: action.goalType, value: undoValue })
      };
    }
    if (action.type === 'food_taught') {
      const previous = action.previousFood;
      return {
        label: 'Learned ' + action.name,
        message: 'Learned ' + action.name + '. You can use it in a food log next time.',
        undo: () => api.post('/api/chat/food/undo', {
          name: action.name,
          hadPrevious: action.hadPrevious ? 'true' : 'false',
          previousName: previous ? previous.name : '',
          previousAliases: previous ? previous.aliases.join(';') : '',
          previousUnit: previous ? previous.unit : '',
          previousCalories: previous ? previous.calories : '',
          previousCarbs: previous ? previous.carbs : '',
          previousProtein: previous ? previous.protein : '',
          previousFat: previous ? previous.fat : '',
          previousKcalPer100g: previous ? previous.kcalPer100g : '',
          previousGramsPerUnit: previous ? previous.gramsPerUnit : ''
        })
      };
    }
    throw new Error('Unsupported detected item.');
  }

  function waterUndo(cups) {
    let remaining = cups;
    return async () => {
      while (remaining > 0) {
        await api.post('/api/water/remove');
        remaining--;
      }
    };
  }

  async function refreshAfterChange() {
    try {
      await refreshCurrentPage();
    } catch (e) {
      addBubble('model', 'The entries changed, but this page could not refresh: ' + e.message);
    }
  }

  function addUndoButton(bubble, entry) {
    if (!entry.undo) {
      const note = document.createElement('span');
      note.className = 'hs-chat-undo-note';
      note.textContent = 'Undo unavailable';
      bubble.appendChild(note);
      return;
    }
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'hs-chat-undo';
    button.textContent = 'Undo';
    entry.undoButton = button;
    button.addEventListener('click', async () => {
      if (entry.undone) return;
      button.disabled = true;
      button.textContent = 'Undoing...';
      try {
        await entry.undo();
      } catch (e) {
        button.disabled = false;
        button.textContent = 'Undo';
        addBubble('model', 'Could not undo ' + entry.label + ': ' + e.message);
        return;
      }
      entry.undone = true;
      button.remove();
      addBubble('model', 'Undone: ' + entry.label);
      await refreshAfterChange();
    });
    bubble.appendChild(button);
  }

  async function undoRecentBatch(username) {
    const batch = getRecentActionBatch(username);
    if (!batch) {
      addBubble('model', 'There is nothing recent to undo in this chat.');
      return;
    }
    let changed = false;
    for (const entry of batch.entries.slice().reverse()) {
      if (entry.undone) continue;
      if (!entry.undo) {
        addBubble('model', 'Undo is unavailable for ' + entry.label + '.');
        continue;
      }
      try {
        await entry.undo();
        entry.undone = true;
        if (entry.undoButton) entry.undoButton.remove();
        changed = true;
      } catch (e) {
        addBubble('model', 'Could not undo ' + entry.label + ': ' + e.message);
      }
    }
    const remaining = batch.entries.filter((entry) => !entry.undone);
    if (remaining.length) batch.entries = remaining;
    else recentActionBatches.delete(username);
    if (changed) {
      addBubble('model', 'Undid the last action batch.');
      await refreshAfterChange();
    } else if (!remaining.length) {
      addBubble('model', 'There is nothing recent to undo in this chat.');
    }
  }

  async function replaceLastFood(username, action) {
    const batch = getRecentActionBatch(username);
    const previous = batch && batch.entries.slice().reverse()
      .find((entry) => !entry.undone && entry.action.type === 'food');
    if (!previous || !previous.undo) {
      addBubble('model', 'There is no recent food item I can safely change.');
      return;
    }
    try {
      await previous.undo();
      previous.undone = true;
      if (previous.undoButton) previous.undoButton.remove();
      const saved = await saveAction(action);
      const replacement = { ...saved, action, undone: false };
      const bubble = addBubble('model', 'Updated: ' + replacement.label);
      addUndoButton(bubble, replacement);
      recentActionBatches.set(username, { timestamp: Date.now(), entries: [replacement] });
      await refreshAfterChange();
    } catch (e) {
      addBubble('model', 'Could not update the last food item: ' + e.message);
    }
  }

  async function addActions(actions, generation, username) {
    if (!Array.isArray(actions)) return;
    if (actions.length === 1 && actions[0].type === 'undo_last_batch') {
      await undoRecentBatch(username);
      return;
    }
    if (actions.length === 1 && actions[0].type === 'replace_last_food') {
      await replaceLastFood(username, actions[0].food);
      return;
    }

    let changed = false;
    let addedCalories = 0;
    let addedFood = false;
    const successfulEntries = [];
    for (const action of actions) {
      if (generation !== historyGeneration) return;
      try {
        const entry = await saveAction(action);
        if (generation !== historyGeneration) return;
        const batchEntry = { ...entry, action, undone: false };
        successfulEntries.push(batchEntry);
        if (action.type !== 'food_taught') changed = true;
        if (action.type === 'food') {
          addedFood = true;
          addedCalories += Number(action.calories) || 0;
        }
        const bubble = addBubble('model', entry.message || 'Added: ' + entry.label);
        addUndoButton(bubble, batchEntry);
        if (entry.warning) addBubble('model', entry.warning);
      } catch (e) {
        addBubble('model', 'Could not add ' + describeAction(action) + ': ' + e.message);
      }
    }
    if (successfulEntries.length) {
      recentActionBatches.set(username, { timestamp: Date.now(), entries: successfulEntries });
    }
    if (changed) await refreshAfterChange();
    if (addedFood) {
      try {
        const data = await api.get('/api/nutrition');
        const today = Math.round(Number(data.totals.calories) || 0);
        const target = Math.round(Number(data.goals.calories) || 0);
        addBubble('model', 'Total added: ' + Math.round(addedCalories) + ' kcal. Today: ' +
          today + ' / ' + target + ' kcal.');
      } catch (e) {
        addBubble('model', 'Total added: ' + Math.round(addedCalories) + ' kcal.');
      }
    }
  }

  async function loadHistory() {
    let username;
    try {
      const account = await api.get('/api/me');
      username = String(account.username || '').trim().toLowerCase();
      if (!username) throw new Error('Could not identify the signed-in account.');
      if (currentUsername !== username) resetChatMemory(username);
    } catch (e) {
      resetChatMemory('');
      toast(e.message, true);
      return;
    }

    if (historyLoaded) return;
    if (historyPromise) return historyPromise;
    const generation = historyGeneration;
    let request;
    request = (async () => {
      try {
        const history = await api.get('/api/chat');
        if (generation !== historyGeneration || currentUsername !== username) return;
        if (String(history.username || '').trim().toLowerCase() !== username) {
          throw new Error('The chat history account did not match the signed-in account.');
        }
        messages.replaceChildren();
        if (history.messages.length === 0) showWelcome();
        history.messages.forEach((message) => addBubble(message.role, message.text, message.source));
        historyLoaded = true;
        setStatus();
      } catch (e) {
        if (generation === historyGeneration) {
          resetChatMemory('');
          toast(e.message, true);
        }
      } finally {
        if (historyPromise === request) historyPromise = null;
      }
    })();
    historyPromise = request;
    return request;
  }

  async function loadRamadanQuickChip() {
    if (ramadanChipLoaded) return;
    if (ramadanChipPromise) return ramadanChipPromise;
    ramadanChipPromise = (async () => {
      try {
        const ramadan = await api.get('/api/ramadan');
        if (ramadan.enabled && !ramadan.ended) {
          const chip = quickQuestions.querySelector('[data-question="How was my last 7 days?"]');
          if (chip) {
            chip.dataset.question = 'iftar e ki khabo?';
            chip.textContent = 'Iftar ideas';
          }
        }
        ramadanChipLoaded = true;
      } catch (e) {
        toast(e.message, true);
      } finally {
        ramadanChipPromise = null;
      }
    })();
    return ramadanChipPromise;
  }

  function setOpen(open, returnFocus = false) {
    panelOpen = open;
    panel.hidden = !open;
    launcher.setAttribute('aria-expanded', String(open));
    launcher.setAttribute('aria-label', open ? 'Close chat' : 'Open chat');
    rememberState(open);
    if (open) {
      unreadDot.hidden = true;
      loadHistory();
      loadRamadanQuickChip();
      input.focus();
    } else if (returnFocus) {
      launcher.focus();
    }
  }

  async function sendMessage(text) {
    const message = text.trim();
    if (!message || isSending) return;
    await loadHistory();
    if (!historyLoaded || !currentUsername) return;
    if (isSending) return;

    const generation = historyGeneration;
    const username = currentUsername;
    isSending = true;
    input.value = '';
    addBubble('user', message);
    const typing = addBubble('model', 'Thinking...', null, true);
    sendButton.disabled = true;

    try {
      const result = await api.post('/api/chat', { message, username });
      await loadHistory();
      if (generation !== historyGeneration) return;
      if (String(result.username || '').trim().toLowerCase() !== username) {
        resetChatMemory('');
        return;
      }
      typing.remove();
      addBubble(result.reply.role, result.reply.text, result.reply.source);
      setStatus();
      if (!panelOpen) unreadDot.hidden = false;
      await addActions(result.actions, generation, username);
    } catch (e) {
      typing.remove();
      toast(e.message, true);
    } finally {
      isSending = false;
      sendButton.disabled = false;
      if (panelOpen) input.focus();
    }
  }

  // ----- voice input -----
  if (typeof voiceSupported === 'function' && voiceSupported()) {
    micButton.hidden = false;
    langButton.hidden = false;
    const showLang = () => {
      const bangla = voiceLang() === 'bn-BD';
      langButton.textContent = bangla ? 'বাং' : 'EN';
      langButton.title = 'Voice language: ' + (bangla ? 'Bangla' : 'English') + ' (click to switch)';
    };
    showLang();
    langButton.addEventListener('click', () => { setVoiceLang(voiceLang() === 'bn-BD' ? 'en-US' : 'bn-BD'); showLang(); });
    micButton.addEventListener('click', () => {
      listenOnce(micButton, (text) => { input.value = text; sendMessage(text); });
    });
  }

  // Lets other parts of the page (e.g. the dashboard's Quick log) talk through this chat.
  window.HealthSyncChat = {
    open() { if (!panelOpen) setOpen(true); },
    send(text) { if (!panelOpen) setOpen(true); return sendMessage(text); }
  };

  launcher.addEventListener('click', () => setOpen(!panelOpen));
  closeButton.addEventListener('click', () => setOpen(false, true));

  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape' && panelOpen) setOpen(false, true);
  });

  form.addEventListener('submit', (event) => {
    event.preventDefault();
    sendMessage(input.value);
  });

  quickQuestions.addEventListener('click', (event) => {
    const button = event.target.closest('[data-question]');
    if (button) sendMessage(button.dataset.question);
  });

  clearButton.addEventListener('click', async () => {
    await loadHistory();
    if (!historyLoaded || !currentUsername) return;
    const username = currentUsername;
    if (!confirm('Delete your whole chat history?')) return;
    await loadHistory();
    if (!historyLoaded || currentUsername !== username) return;
    const result = await attempt(api.post('/api/chat/clear', { username }));
    if (!result) return;
    if (String(result.username || '').trim().toLowerCase() !== username) {
      resetChatMemory('');
      await loadHistory();
      return;
    }
    messages.replaceChildren();
    showWelcome();
    historyLoaded = true;
    toast('Chat cleared');
  });

  window.addEventListener('pagehide', () => {
    if (panelOpen) setOpen(false);
    resetChatMemory('');
  });

  document.addEventListener('click', (event) => {
    const target = event.target instanceof Element ? event.target.closest('#logout-btn') : null;
    if (!target) return;
    setOpen(false);
    resetChatMemory('');
  }, true);

  window.addEventListener('focus', () => {
    if (panelOpen) loadHistory();
  });

  if (sessionStorage.getItem(stateKey) === 'open') rememberState(false);
})();
