'use strict';
// Shared by the pages with the menu on the left.

const byId = id => document.getElementById(id);

/** The only way to create elements. Text is always set as text, so data from a job page can never run as HTML. */
function element(tag, text, className) {
  const node = document.createElement(tag);
  if (text !== undefined && text !== null) node.textContent = text;
  if (className) node.className = className;
  return node;
}

function icon(path) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('aria-hidden', 'true');
  const line = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  line.setAttribute('d', path);
  svg.append(line);
  return svg;
}

// Storage can be blocked by the browser; the page then works without remembering.
function remember(key, value) {
  try { localStorage.setItem(key, value); } catch { /* not remembered */ }
}

function remembered(key) {
  try { return localStorage.getItem(key); } catch { return null; }
}

function csrfToken() {
  const cookie = document.cookie.split('; ').find(entry => entry.startsWith('XSRF-TOKEN='));
  return cookie ? decodeURIComponent(cookie.substring('XSRF-TOKEN='.length)) : '';
}

/** Returns the answer of the app, or fails with a sentence for the user. */
async function request(path, method = 'GET', body) {
  const headers = method === 'GET' ? {} : { 'X-XSRF-TOKEN': csrfToken() };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const response = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  if (response.status === 401) {
    location.reload(); // The session is over; the page leads to the login.
    throw new Error('Please sign in.');
  }
  if (response.status === 404 && method === 'GET') return null;
  if (!response.ok) throw new Error(await reason(response));
  return response;
}

async function reason(response) {
  let detail = null;
  try { detail = (await response.json()).detail; } catch { /* no explanation */ }
  if (detail) return detail;
  return response.status === 409 ? 'This has changed in the meantime. Please look again.' : 'The app answered with ' + response.status + '.';
}

/** Returns the JSON of the answer, or null if there is none. */
async function call(path, method, body) {
  const response = await request(path, method, body);
  const text = response ? await response.text() : '';
  return text ? JSON.parse(text) : null;
}

/** Saves the answer as a file, under the name that the app gives it. */
async function download(path) {
  const response = await request(path);
  const link = element('a');
  link.download = /filename="([^"]+)"/.exec(response.headers.get('Content-Disposition'))[1];
  link.href = URL.createObjectURL(await response.blob());
  link.click();
  // Not at once: the browser may not have started to read it.
  setTimeout(() => URL.revokeObjectURL(link.href), 60000);
}

function showNote(text) { byId('note').textContent = text; }

function showError(error) {
  showNote(error instanceof TypeError ? 'The app does not answer. Is it still running?' : 'That did not work: ' + error.message);
}

const drawn = new Map();

/** Draws a part of the page only if its data has changed. Drawing always would lose the keyboard focus. */
function drawIfChanged(node, data, build) {
  const text = JSON.stringify(data);
  if (drawn.get(node) === text) return;
  drawn.set(node, text);
  node.replaceChildren(...[build(data)].flat());
}

const plural = (count, word) => count + ' ' + word + (count === 1 ? '' : 's');
const clock = new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Kolkata', hour: '2-digit', minute: '2-digit' });
const day = new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Kolkata', day: 'numeric', month: 'short' });
const timeOf = at => at ? clock.format(new Date(at)) : '';
const dayOf = at => at ? day.format(new Date(at)) : '';
/** "LINKEDIN_POST_SCOUT" becomes "Linkedin post scout". */
const words = name => name ? name.charAt(0) + name.slice(1).toLowerCase().replaceAll('_', ' ') : '';
const joined = (...parts) => parts.filter(Boolean).join(' · ');

function button(text, action, className) {
  const node = element('button', text, className);
  node.type = 'button';
  node.addEventListener('click', async () => {
    node.disabled = true;
    try { await action(); } catch (error) { showError(error); } finally { node.disabled = false; }
  });
  return node;
}

/** Only real web addresses become links: one from a page could also be "javascript:...". */
function webLink(address, text) {
  if (!/^https:\/\//.test(address ?? '')) return element('span');
  const link = element('a', text);
  link.href = address;
  link.target = '_blank';
  link.rel = 'noopener noreferrer';
  return link;
}

function facts(entries) {
  const list = element('dl');
  for (const [name, value] of entries) {
    if (value !== null && value !== undefined && value !== '') list.append(element('dt', name), element('dd', value));
  }
  return list;
}

const unfolded = new Set();

/** One short line that opens on a click. {@code fill} makes the details, only when they are wanted. */
function row(key, line, fill) {
  const node = element('details', null, 'row');
  const head = element('summary');
  head.append(...line);
  const inside = element('div', null, 'inside');
  node.append(head, inside);
  const open = async () => {
    try { inside.replaceChildren(...[await fill()].flat().filter(Boolean)); } catch (error) { showError(error); }
  };
  node.addEventListener('toggle', () => {
    if (node.open && !unfolded.has(key)) { unfolded.add(key); open(); }
    if (!node.open) unfolded.delete(key);
  });
  // Drawn again while it was open.
  if (unfolded.has(key)) { node.open = true; open(); }
  return node;
}

const badge = (text, kind = '') => element('span', text, 'badge ' + kind);

/** Verdicts, and what the models were asked. A query is such as "job=12". */
async function checks(...queries) {
  const answers = await Promise.all(queries.map(query => call('/api/checks?' + query)));
  const verdicts = answers.flatMap(answer => answer.verdicts);
  const calls = answers.flatMap(answer => answer.calls);
  const nodes = [element('h3', 'Checks')];
  if (!verdicts.length) nodes.push(element('p', 'Nothing was checked here yet.', 'quiet'));
  for (const verdict of verdicts) {
    const line = element('p');
    const good = verdict.verdict === 'PASSED';
    line.append(badge(good ? 'Right' : verdict.verdict === 'FAILED' ? 'Not right' : 'Rules only', good ? 'good'
      : verdict.verdict === 'FAILED' ? 'bad' : ''), ' ' + joined(words(verdict.agent), verdict.checkedBy && 'checked by ' + verdict.checkedBy,
      dayOf(verdict.at) + ' ' + timeOf(verdict.at)));
    nodes.push(line);
    if (verdict.problems.length) {
      const list = element('ul');
      list.append(...verdict.problems.map(problem => element('li', problem)));
      nodes.push(list);
    }
  }
  if (calls.length) nodes.push(element('h3', 'Questions to the AI'), ...calls.map(call => modelCall(call.model,
    joined(words(call.task), words(call.outcome), call.durationMs !== null && (call.durationMs / 1000).toFixed(1) + ' s'), call.prompt, call.reply)));
  return nodes;
}

function modelCall(model, about, prompt, reply) {
  const node = element('details', null, 'call');
  const head = element('summary', joined(model, about));
  node.append(head, element('h4', 'Question'), element('pre', prompt ?? ''), element('h4', 'Answer'), element('pre', reply ?? 'None.'));
  return node;
}

/** The journal of an agent. Questions to a model open on a click. */
async function journal(agentRun) {
  const events = await call('/api/agent-runs/' + agentRun + '/events') ?? [];
  const list = element('ul', null, 'story');
  list.append(...events.map(event => {
    const line = element('li', timeOf(event.at) + ' ' + event.message);
    if (event.detail) {
      const more = element('details', null, 'call');
      more.append(element('summary', event.kind === 'PROMPT' ? 'The question' : event.kind === 'MODEL_REPLY' ? 'The answer' : 'More'),
        element('pre', JSON.stringify(event.detail, null, 2).replaceAll('\\n', '\n')));
      line.append(more);
    }
    return line;
  }));
  return events.length ? list : element('p', 'Nothing to tell yet.', 'quiet');
}

const STATES = { RUNNING: ['Working', 'work'], DONE: ['Done', 'good'], SUCCEEDED: ['Done', 'good'], PARTIAL: ['Partly done', 'you'],
  STOPPED: ['Stopped', 'bad'], FAILED: ['Problem', 'bad'] };
const stateBadge = status => badge(...(STATES[status] ?? ['Waiting', '']));

function drawBanners(banners) {
  drawIfChanged(byId('banners'), banners, () => banners.map(banner => {
    const node = element('p', banner.text + ' ', 'banner ' + (banner.kind === 'GMAIL' ? 'info' : ''));
    if (banner.page && banner.page !== location.pathname) {
      const link = element('a', 'Show me');
      link.href = banner.page;
      node.append(link);
    }
    return node;
  }));
}

/** Draws the page now, and again whenever the app says that something changed. */
function live(refresh) {
  let busy = false;
  let again = false;
  const draw = async () => {
    if (busy) { again = true; return; }
    busy = true;
    try {
      const status = await call('/api/status');
      drawBanners(status.banners);
      await refresh(status);
      if (byId('note').textContent.startsWith('The app does not answer')) showNote('');
    } catch (error) { showError(error); }
    busy = false;
    if (again) { again = false; draw(); }
  };
  const news = new EventSource('/api/changes');
  news.addEventListener('changed', draw);
  news.addEventListener('error', () => {
    // The browser tries again by itself, unless the app refused.
    if (news.readyState === EventSource.CLOSED) setTimeout(() => location.reload(), 10000);
    showNote('The app does not answer. Is it still running?');
  });
  draw();
  return draw;
}

const isReady = (job, goodFrom) => job.read && job.score >= goodFrom && job.applyHere !== false && !job.claimedOn
  && !job.manualReason && job.decision !== 'REJECTED';

/** Jobs that only the user can go on with. */
const isForUser = (job, goodFrom) => job.decision !== 'REJECTED' && (job.claimStatus === 'UNCONFIRMED'
  || (!job.claimedOn && (Boolean(job.manualReason) || (job.applyHere === false && job.score >= goodFrom))));

const decide = (job, decision) => call('/api/portals/jobs/' + job.id + '/decision'
  + (decision ? '?decision=' + decision : ''), 'POST');

(function drawMenu() {
  const pages = [['/', 'Today', 'M3 11l9-8 9 8v10H3z'], ['/jobs.html', 'Jobs', 'M4 8h16v12H4zM9 8V4h6v4'],
    ['/posts.html', 'LinkedIn posts', 'M4 4h16v12H9l-5 4z'], ['/companies.html', 'Target companies', 'M4 21V3h10v18M14 9h6v12M8 7h2M8 11h2M8 15h2'],
    ['/actions.html', 'Contacts & Actions', 'M4 12l5 5L20 6'], ['/runs.html', 'Runs', 'M12 3a9 9 0 1 0 .1 0M12 7v5l3 3'],
    ['/settings.html', 'Settings', 'M4 7h16M4 12h16M4 17h16M8 5v4M16 10v4M10 15v4'], ['/help.html', 'Help', 'M9 9a3 3 0 1 1 3 4v2M12 18v1']];
  const menu = byId('menu');
  const fold = element('button');
  fold.type = 'button';
  fold.append(icon('M3 4h18v16H3zM9 4v16'), element('span', 'Job Hunt Agent'));
  const apply = folded => {
    menu.classList.toggle('folded', folded);
    fold.setAttribute('aria-expanded', String(!folded));
    fold.setAttribute('aria-label', folded ? 'Unfold the menu' : 'Fold the menu');
  };
  fold.addEventListener('click', () => {
    const folded = !menu.classList.contains('folded');
    apply(folded);
    remember('menu.folded', folded);
  });
  apply(remembered('menu.folded') === 'true');
  const banners = element('div');
  banners.id = 'banners';
  banners.setAttribute('role', 'status');
  document.querySelector('main').prepend(banners);
  menu.append(fold, ...pages.map(([path, name, shape]) => {
    const link = element('a');
    link.href = path;
    link.title = name;
    link.append(icon(shape), element('span', name));
    if (location.pathname === path) link.setAttribute('aria-current', 'page');
    return link;
  }));
})();
