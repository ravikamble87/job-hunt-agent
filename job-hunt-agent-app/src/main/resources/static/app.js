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

/** Returns the JSON of the answer, or null if it has none. */
async function call(path, method = 'GET') {
  const response = await fetch(path, { method, headers: method === 'GET' ? {} : { 'X-XSRF-TOKEN': csrfToken() } });
  if (response.status === 401) {
    location.reload(); // The session is over; the page leads to the login.
    throw new Error('Please sign in.');
  }
  if (!response.ok) throw new Error('The app answered with ' + response.status + '.');
  const text = await response.text();
  return text ? JSON.parse(text) : null;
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

const isReady = (job, goodFrom) => job.read && job.score >= goodFrom && job.applyHere !== false && !job.claimedOn
  && !job.manualReason && job.decision !== 'REJECTED';

/** Jobs that only the user can go on with. */
const isForUser = (job, goodFrom) => job.decision !== 'REJECTED' && (job.claimStatus === 'UNCONFIRMED'
  || (!job.claimedOn && (Boolean(job.manualReason) || (job.applyHere === false && job.score >= goodFrom))));

const decide = (job, decision) => call('/api/portals/jobs/' + job.id + '/decision'
  + (decision ? '?decision=' + decision : ''), 'POST');

(function drawMenu() {
  const pages = [['/', 'Today', 'M3 11l9-8 9 8v10H3z'], ['/jobs.html', 'Jobs', 'M4 8h16v12H4zM9 8V4h6v4'],
    ['/run/today', 'Practice run', 'M5 4l14 8-14 8z'], ['/tools.html', 'Tools', 'M4 7h16M4 12h16M4 17h16']];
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
  menu.append(fold, ...pages.map(([path, name, shape]) => {
    const link = element('a');
    link.href = path;
    link.title = name;
    link.append(icon(shape), element('span', name));
    if (location.pathname === path) link.setAttribute('aria-current', 'page');
    return link;
  }));
})();
