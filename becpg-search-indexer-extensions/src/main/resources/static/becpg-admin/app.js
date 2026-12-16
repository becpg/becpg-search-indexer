/*
 * beCPG Search Indexer admin UI.
 * Polls the status API every 5 seconds, keeps an in-memory lag history per instance
 * and exposes the operator actions to admin users, with an in-page confirmation step.
 */
(function () {
  'use strict';

  const API_BASE = '../becpg/api/v1';
  const REFRESH_INTERVAL_MS = 5000;
  const HISTORY_WINDOW_MS = 10 * 60 * 1000;
  const ACTION_LABELS = {
    'pause': 'pause continuous indexing',
    'resume': 'resume continuous indexing',
    'replay-dlq': 'replay the dead-letter queue',
    'reindex-from': 'reindex every node committed since'
  };

  const state = {
    role: null,
    selectedId: null,
    instances: {},
    history: {},
    pendingAction: null,
    timer: null
  };

  function byId(id) {
    return document.getElementById(id);
  }

  async function fetchJson(path, options) {
    const response = await fetch(API_BASE + path, Object.assign({ credentials: 'same-origin', cache: 'no-store' }, options || {}));
    let body = null;
    try {
      body = await response.json();
    } catch (e) {
      body = null;
    }
    return { status: response.status, ok: response.ok, body: body };
  }

  function formatNumber(value) {
    if (value === null || value === undefined) {
      return '-';
    }
    return Number(value).toLocaleString('en-US');
  }

  function formatSeconds(value) {
    if (value === null || value === undefined) {
      return '-';
    }
    if (value < 120) {
      return value + ' s';
    }
    if (value < 7200) {
      return Math.round(value / 60) + ' min';
    }
    return (value / 3600).toFixed(1) + ' h';
  }

  function formatBytes(value) {
    if (value === null || value === undefined) {
      return '-';
    }
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    let size = value;
    let unit = 0;
    while (size >= 1024 && unit < units.length - 1) {
      size /= 1024;
      unit++;
    }
    return size.toFixed(unit === 0 ? 0 : 1) + ' ' + units[unit];
  }

  function formatTime(epochMs) {
    if (!epochMs) {
      return '-';
    }
    return new Date(epochMs).toISOString().replace('T', ' ').replace(/\.\d+Z$/, ' UTC');
  }

  function backlogs(instance) {
    return [instance.outboxBacklog, instance.aclBacklog, instance.embeddingBacklog, instance.closureBacklog]
      .map(function (value) { return value === null || value === undefined ? '-' : formatNumber(value); })
      .join(' / ');
  }

  function cell(text, className) {
    const td = document.createElement('td');
    td.textContent = text;
    if (className) {
      td.className = className;
    }
    return td;
  }

  function badgeCell(text, className) {
    const td = document.createElement('td');
    const span = document.createElement('span');
    span.className = 'state ' + className;
    span.textContent = text || '-';
    td.appendChild(span);
    return td;
  }

  function renderRow(instance) {
    const row = document.createElement('tr');
    row.dataset.id = instance.id;
    if (instance.id === state.selectedId) {
      row.className = 'selected';
    }
    row.appendChild(cell(instance.id));
    row.appendChild(badgeCell(instance.state, 'state-' + instance.state));
    row.appendChild(cell(formatSeconds(instance.lagSeconds), 'num'));
    row.appendChild(cell(formatNumber(instance.approxTransactionsRemaining), 'num'));
    row.appendChild(cell(backlogs(instance), 'num'));
    row.appendChild(cell(formatNumber(instance.deadLetterSize), 'num'));
    row.appendChild(cell(formatNumber(instance.nodesInIndex), 'num'));
    row.appendChild(cell(formatBytes(instance.storeSizeBytes), 'num'));
    row.appendChild(badgeCell(instance.clusterHealth, 'health-' + instance.clusterHealth));
    row.appendChild(cell(instance.lastError || '', instance.lastError ? 'error' : ''));
    row.addEventListener('click', function () {
      selectInstance(instance.id);
    });
    return row;
  }

  function renderTable(instances) {
    const body = byId('cell-rows');
    body.replaceChildren();
    if (instances.length === 0) {
      const row = document.createElement('tr');
      row.appendChild(cell('No instance', 'muted'));
      body.appendChild(row);
      return;
    }
    instances.forEach(function (instance) {
      body.appendChild(renderRow(instance));
    });
  }

  function recordHistory(instances, now) {
    instances.forEach(function (instance) {
      const points = state.history[instance.id] || [];
      if (instance.lagSeconds !== null && instance.lagSeconds !== undefined) {
        points.push({ t: now, lag: instance.lagSeconds });
      }
      state.history[instance.id] = points.filter(function (point) { return now - point.t <= HISTORY_WINDOW_MS; });
    });
  }

  function cssVar(name) {
    return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  }

  function drawSparkline(points) {
    const canvas = byId('lag-chart');
    const ratio = window.devicePixelRatio || 1;
    const width = canvas.clientWidth || 480;
    const height = canvas.clientHeight || 120;
    canvas.width = width * ratio;
    canvas.height = height * ratio;
    const ctx = canvas.getContext('2d');
    ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
    ctx.clearRect(0, 0, width, height);
    if (points.length < 2) {
      ctx.fillStyle = cssVar('--muted');
      ctx.fillText('Collecting samples...', 8, height / 2);
      return;
    }
    const padding = 6;
    const maxLag = Math.max(1, Math.max.apply(null, points.map(function (point) { return point.lag; })));
    const start = points[0].t;
    const span = Math.max(1, points[points.length - 1].t - start);
    const x = function (t) { return padding + (t - start) / span * (width - 2 * padding); };
    const y = function (lag) { return height - padding - lag / maxLag * (height - 2 * padding); };

    ctx.beginPath();
    points.forEach(function (point, index) {
      if (index === 0) {
        ctx.moveTo(x(point.t), y(point.lag));
      } else {
        ctx.lineTo(x(point.t), y(point.lag));
      }
    });
    ctx.strokeStyle = cssVar('--chart-line');
    ctx.lineWidth = 2;
    ctx.stroke();
    ctx.lineTo(x(points[points.length - 1].t), height - padding);
    ctx.lineTo(x(start), height - padding);
    ctx.closePath();
    ctx.fillStyle = cssVar('--chart-fill');
    ctx.fill();
  }

  function addEntry(list, label, value) {
    const dt = document.createElement('dt');
    dt.textContent = label;
    const dd = document.createElement('dd');
    dd.textContent = value === null || value === undefined || value === '' ? '-' : String(value);
    list.appendChild(dt);
    list.appendChild(dd);
  }

  function renderDetailList(instance) {
    const list = byId('detail-list');
    list.replaceChildren();
    const cycle = instance.lastCycle || {};
    const job = instance.adminJob || {};
    addEntry(list, 'Watermark', formatTime(instance.watermarkEpochMs));
    addEntry(list, 'Latest DB commit', formatTime(instance.dbMaxCommitTimeEpochMs));
    addEntry(list, 'Lag', formatSeconds(instance.lagSeconds));
    addEntry(list, 'Catch-up estimate', formatSeconds(instance.estimatedCatchUpSeconds));
    addEntry(list, 'Last cycle', cycle.status ? cycle.status + ' (' + formatTime(cycle.fromEpochMs) + ' to ' + formatTime(cycle.toEpochMs) + ')' : '-');
    addEntry(list, 'Read / write / skip', cycle.status ? [cycle.readCount, cycle.writeCount, cycle.skipCount].map(formatNumber).join(' / ') : '-');
    addEntry(list, 'Admin job', job.action ? job.action + ': ' + job.status + ' - ' + (job.message || '') : '-');
    addEntry(list, 'Index size', formatBytes(instance.storeSizeBytes));
    addEntry(list, 'Checked at', instance.checkedAt);
    addEntry(list, 'Errors', (instance.errors || []).join('; '));
  }

  function renderDetail() {
    const instance = state.instances[state.selectedId];
    const panel = byId('detail');
    if (!instance) {
      panel.hidden = true;
      return;
    }
    panel.hidden = false;
    byId('detail-title').textContent = 'Instance ' + instance.id;
    const badge = byId('detail-state');
    badge.textContent = instance.state;
    badge.className = 'state state-' + instance.state;
    renderDetailList(instance);
    const points = state.history[instance.id] || [];
    drawSparkline(points);
    byId('lag-caption').textContent = points.length + ' samples, current lag ' + formatSeconds(instance.lagSeconds);
    byId('actions').hidden = state.role !== 'ADMIN';
  }

  function selectInstance(id) {
    state.selectedId = id;
    cancelConfirm();
    renderTable(Object.values(state.instances));
    renderDetail();
  }

  function showBanner(message) {
    const banner = byId('banner');
    banner.textContent = message || '';
    banner.hidden = !message;
  }

  async function refresh() {
    try {
      const result = await fetchJson('/status');
      if (!result.ok || !result.body) {
        showBanner('Status request failed (HTTP ' + result.status + ')');
        return;
      }
      showBanner('');
      const instances = result.body.instances || [];
      const now = Date.now();
      state.instances = {};
      instances.forEach(function (instance) { state.instances[instance.id] = instance; });
      recordHistory(instances, now);
      if (!state.selectedId && instances.length > 0) {
        state.selectedId = instances[0].id;
      }
      renderTable(instances);
      renderDetail();
      byId('refresh-info').textContent = 'Updated ' + new Date(now).toLocaleTimeString();
    } catch (e) {
      showBanner('Status request failed: ' + e.message);
    }
  }

  function schedule() {
    if (state.timer) {
      clearInterval(state.timer);
      state.timer = null;
    }
    if (byId('auto-refresh').checked) {
      state.timer = setInterval(refresh, REFRESH_INTERVAL_MS);
    }
  }

  async function loadWhoami() {
    const result = await fetchJson('/whoami');
    if (result.ok && result.body) {
      state.role = result.body.role;
      byId('whoami').textContent = result.body.name + ' (' + result.body.role.toLowerCase() + ')';
    }
  }

  function reindexFromValue() {
    const value = byId('reindex-from').value;
    if (!value) {
      return null;
    }
    const epochMs = Date.parse(value + 'Z');
    return isNaN(epochMs) ? null : epochMs;
  }

  function askConfirm(action) {
    const request = { action: action };
    let text = 'Really ' + ACTION_LABELS[action];
    if (action === 'reindex-from') {
      request.fromTime = reindexFromValue();
      if (request.fromTime === null) {
        showResult('Pick a start date first.', false);
        return;
      }
      text += ' ' + formatTime(request.fromTime);
    }
    state.pendingAction = request;
    byId('confirm-text').textContent = text + ' on instance ' + state.selectedId + '?';
    byId('confirm').hidden = false;
  }

  function cancelConfirm() {
    state.pendingAction = null;
    byId('confirm').hidden = true;
  }

  function showResult(message, ok) {
    const result = byId('action-result');
    result.textContent = message;
    result.className = 'small ' + (ok ? 'result-ok' : 'result-bad');
  }

  async function runPendingAction() {
    const request = state.pendingAction;
    cancelConfirm();
    if (!request) {
      return;
    }
    try {
      const result = await fetchJson('/actions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(request)
      });
      const message = result.body && result.body.message ? result.body.message : 'HTTP ' + result.status;
      showResult(request.action + ': ' + message, result.ok);
      refresh();
    } catch (e) {
      showResult(request.action + ' failed: ' + e.message, false);
    }
  }

  function bindActions() {
    document.querySelectorAll('[data-action]').forEach(function (button) {
      button.addEventListener('click', function () {
        askConfirm(button.dataset.action);
      });
    });
    byId('confirm-yes').addEventListener('click', runPendingAction);
    byId('confirm-no').addEventListener('click', cancelConfirm);
    byId('auto-refresh').addEventListener('change', schedule);
  }

  async function init() {
    bindActions();
    await loadWhoami();
    await refresh();
    schedule();
  }

  document.addEventListener('DOMContentLoaded', init);
})();
