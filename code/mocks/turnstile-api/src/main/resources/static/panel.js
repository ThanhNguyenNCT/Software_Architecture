/*
 * Thanh điều khiển demo (?panel=1), spec 8.5: chỉnh độ trễ và tỉ lệ lỗi (GET/PUT /gates/config), bảng kiosk dựng
 * từ kiosk-heartbeat, nhật ký 20 sự kiện gần nhất. Nhận sự kiện qua window.GatePage.onEvent (không mở
 * EventSource thứ hai). Mọi chữ từ dữ liệu ghi bằng textContent.
 */
(function () {
  'use strict';

  var page = window.GatePage;
  var mount = document.getElementById('panel-root');
  if (!page || !page.params.panel || !mount) return;

  var DEFAULT = { latencyMs: 120, failureRate: 0 };
  var STALE_MS = 15000; // 3 nhịp tim
  var LOG_MAX = 20;

  // ---- DOM helpers ----
  function el(tag, attrs, children) {
    var node = document.createElement(tag);
    Object.keys(attrs || {}).forEach(function (k) {
      if (k === 'text') node.textContent = attrs[k];
      else if (k === 'className') node.className = attrs[k];
      else node.setAttribute(k, attrs[k]);
    });
    (children || []).forEach(function (c) { node.appendChild(c); });
    return node;
  }

  function pad(n) {
    return (n < 10 ? '0' : '') + n;
  }

  function clock(iso) {
    if (!iso) return '–';
    var d = new Date(iso);
    if (isNaN(d.getTime())) return '–';
    return pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds());
  }

  function ms(n) {
    return Number(n).toLocaleString('vi-VN') + ' ms';
  }

  // ---- Điều khiển cấu hình ----
  var latency = el('input', { type: 'range', min: '0', max: '10000', step: '10', id: 'pc-latency' });
  var latencyOut = el('output', { 'for': 'pc-latency', className: 'pc-value' });
  var failure = el('input', { type: 'range', min: '0', max: '100', step: '1', id: 'pc-failure' });
  var failureOut = el('output', { 'for': 'pc-failure', className: 'pc-value' });
  var applyBtn = el('button', { type: 'button', className: 'pc-btn pc-primary', text: 'Áp dụng' });
  var brokenBtn = el('button', { type: 'button', className: 'pc-btn', text: 'Cổng hỏng hẳn' });
  var resetBtn = el('button', { type: 'button', className: 'pc-btn', text: 'Về mặc định' });
  var message = el('p', { className: 'pc-message', role: 'status', 'aria-live': 'polite' });

  function showSliders(cfg) {
    latency.value = String(cfg.latencyMs);
    failure.value = String(Math.round(cfg.failureRate * 100));
    syncOutputs();
  }

  function syncOutputs() {
    latencyOut.textContent = ms(latency.value);
    failureOut.textContent = failure.value + ' %';
  }

  function say(text, kind) {
    message.textContent = text;
    message.setAttribute('data-kind', kind || 'info');
  }

  function loadConfig() {
    return fetch('/gates/config', { cache: 'no-store' })
      .then(function (r) {
        if (!r.ok) throw new Error('HTTP ' + r.status);
        return r.json();
      })
      .then(showSliders)
      .catch(function () { say('Không đọc được cấu hình của mock.', 'bad'); });
  }

  function putConfig(cfg) {
    say('Đang áp dụng…');
    return fetch('/gates/config', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(cfg)
    }).then(function (r) {
      if (r.status === 204) {
        showSliders(cfg);
        say('Đã áp dụng: độ trễ ' + ms(cfg.latencyMs) + ', tỉ lệ lỗi ' + Math.round(cfg.failureRate * 100) + ' %.',
          'ok');
        return;
      }
      return r.json().then(function (p) {
        say('Lỗi ' + r.status + ': ' + (p && p.detail ? p.detail : 'không rõ'), 'bad');
      }, function () {
        say('Lỗi ' + r.status + '.', 'bad');
      });
    }).catch(function () { say('Không gọi được mock.', 'bad'); });
  }

  latency.addEventListener('input', syncOutputs);
  failure.addEventListener('input', syncOutputs);
  applyBtn.addEventListener('click', function () {
    putConfig({ latencyMs: Number(latency.value), failureRate: Number(failure.value) / 100 });
  });
  brokenBtn.addEventListener('click', function () {
    putConfig({ latencyMs: Number(latency.value), failureRate: 1 });
  });
  resetBtn.addEventListener('click', function () {
    putConfig({ latencyMs: DEFAULT.latencyMs, failureRate: DEFAULT.failureRate });
  });

  // ---- Bảng kiosk ----
  var kiosks = {}; // kioskId -> { data, receivedAt }
  var kioskBody = el('tbody');

  function renderKiosks() {
    while (kioskBody.firstChild) kioskBody.removeChild(kioskBody.firstChild);
    var ids = Object.keys(kiosks).sort();
    if (ids.length === 0) {
      kioskBody.appendChild(el('tr', {}, [el('td', { colspan: '5', className: 'pc-empty',
        text: 'Chưa có nhịp tim nào (kiosk gửi mỗi 5 s).' })]));
      return;
    }
    var now = Date.now();
    ids.forEach(function (id) {
      var k = kiosks[id];
      var age = Math.max(0, Math.round((now - k.receivedAt) / 1000));
      var stale = now - k.receivedAt > STALE_MS;
      var net = el('td', { text: k.data.online ? 'online' : 'OFFLINE',
        className: k.data.online ? 'pc-ok' : 'pc-warn' });
      var beat = el('td', { text: stale ? 'mất nhịp tim (' + age + ' s)' : age + ' s trước',
        className: stale ? 'pc-bad' : '' });
      kioskBody.appendChild(el('tr', { 'data-stale': stale ? 'true' : 'false' }, [
        el('td', { text: id, className: 'pc-mono' }),
        net,
        el('td', { text: String(k.data.outboxSize), className: 'pc-num' }),
        el('td', { text: clock(k.data.lastSyncAt) }),
        beat
      ]));
    });
  }

  // ---- Nhật ký ----
  var logList = el('ol', { className: 'pc-log', reversed: 'reversed' });

  function log(time, who, kind, detail, cls) {
    var row = el('li', { className: cls || '' }, [
      el('span', { className: 'pc-mono', text: clock(time) }),
      el('span', { className: 'pc-mono', text: who }),
      el('span', { className: 'pc-kind', text: kind }),
      el('span', { text: detail })
    ]);
    logList.insertBefore(row, logList.firstChild);
    while (logList.children.length > LOG_MAX) logList.removeChild(logList.lastChild);
  }

  page.onEvent(function (name, d) {
    if (name === 'kiosk-heartbeat') {
      var prev = kiosks[d.kioskId];
      kiosks[d.kioskId] = { data: d, receivedAt: Date.now() };
      // Nhịp tim đến mỗi 5 s/kiosk: chỉ ghi nhật ký khi kiosk mới xuất hiện hoặc đổi online/offline.
      if (!prev || prev.data.online !== d.online) {
        log(d.at, d.kioskId, d.online ? 'kiosk online' : 'kiosk OFFLINE',
          'outbox ' + d.outboxSize, d.online ? 'pc-ok' : 'pc-warn');
      }
      renderKiosks();
    } else if (name === 'gate-opened') {
      log(d.at, d.gateId, 'mở cổng', d.employeeId + '  ' + d.direction + '  ' + ms(d.latencyMs), 'pc-ok');
    } else if (name === 'gate-rejected') {
      log(d.at, d.gateId, 'từ chối', page.reasonText(d.reason), 'pc-bad');
    } else if (name === 'gate-unavailable') {
      log(d.at, d.gateId, 'cổng lỗi', ms(d.latencyMs), 'pc-bad');
    }
  });

  // ---- Dựng panel ----
  function section(title, children) {
    return el('section', { className: 'pc-section' }, [el('h2', { text: title })].concat(children));
  }

  function row(label, input, output, hint) {
    return el('div', { className: 'pc-row' }, [
      el('label', { 'for': input.id, text: label }), input, output, el('span', { className: 'pc-hint', text: hint })
    ]);
  }

  var table = el('div', { className: 'pc-table-wrap' }, [el('table', { className: 'pc-table' }, [
    el('thead', {}, [el('tr', {}, ['Kiosk', 'Mạng', 'Outbox', 'Đồng bộ cuối', 'Nhịp tim'].map(function (h) {
      return el('th', { scope: 'col', text: h });
    }))]),
    kioskBody
  ])]);

  mount.appendChild(el('div', { className: 'pc', 'aria-label': 'Điều khiển demo' }, [
    section('Điều khiển demo', [
      row('Độ trễ cổng', latency, latencyOut, '0 – 10 000'),
      row('Tỉ lệ lỗi', failure, failureOut, '0 – 100'),
      el('div', { className: 'pc-actions' }, [applyBtn, brokenBtn, resetBtn]),
      message
    ]),
    section('Kiosk', [table]),
    section('Nhật ký (' + LOG_MAX + ' dòng gần nhất)', [logList])
  ]));

  showSliders(DEFAULT);
  renderKiosks();
  loadConfig();
  setInterval(renderKiosks, 1000);
})();
