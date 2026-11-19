/*
 * Trang mô phỏng cổng (turnstile-mock, T41): nối luồng SSE GET /gates/stream với window.GateDemoB của fragment
 * cổng (docs/design/gates/gate-b.html). SSE lỗi thì hỏi GET /gates/{gate}/status mỗi 1 s.
 *
 * Tham số URL: ?gate=BD-G01 (cổng hiển thị), ?kiosk=BD-K01 (kiosk đứng ở cổng này), ?panel=1 (thanh điều khiển).
 * Expose window.GatePage = { params, onEvent(fn), reasonText(slug) } cho panel.js; fn(name, data) nhận MỌI sự
 * kiện, không lọc. Chữ lấy từ dữ liệu chỉ ghi bằng textContent.
 */
(function () {
  'use strict';

  var ID = /^[A-Za-z0-9_-]{1,64}$/;
  var query = new URLSearchParams(window.location.search);

  function idParam(name, fallback) {
    var v = query.get(name);
    return v && ID.test(v) ? v : fallback;
  }

  var params = {
    gate: idParam('gate', 'BD-G01'),
    kiosk: idParam('kiosk', 'BD-K01'),
    panel: query.get('panel') === '1'
  };

  var REASON = {
    'qr-malformed': 'mã không đọc được',
    'qr-expired': 'mã hết hạn',
    'signature-invalid': 'mã không hợp lệ',
    'key-unknown': 'khóa ký không xác định',
    'code-already-used': 'mã đã dùng',
    'employee-revoked': 'nhân viên bị khóa',
    'kiosk-revoked': 'kiosk bị thu hồi',
    'kiosk-unauthenticated': 'kiosk chưa xác thực',
    'config-stale': 'cấu hình kiosk quá cũ',
    'outbox-unavailable': 'không ghi được outbox',
    'timeout': 'hết thời gian chờ'
  };

  /** Slug lý do từ chối → chữ tiếng Việt; http-<n> → "máy chủ lỗi (<n>)"; slug lạ giữ nguyên. */
  function reasonText(slug) {
    if (Object.prototype.hasOwnProperty.call(REASON, slug)) return REASON[slug];
    var m = /^http-(\d+)$/.exec(slug || '');
    if (m) return 'máy chủ lỗi (' + m[1] + ')';
    return String(slug);
  }

  var EVENTS = ['gate-opened', 'gate-rejected', 'gate-unavailable', 'kiosk-heartbeat'];
  var listeners = [];
  var kioskOnline = null; // null = chưa nhận heartbeat nào của kiosk này: coi như online

  function gate() {
    return window.GateDemoB;
  }

  /** Phản ứng của cổng theo bảng spec 8.3, chỉ với sự kiện của cổng/kiosk đang hiển thị. */
  function react(name, d) {
    if (name === 'kiosk-heartbeat') {
      if (d.kioskId === params.kiosk) kioskOnline = d.online === true;
      return;
    }
    if (d.gateId !== params.gate || !gate()) return;
    if (name === 'gate-opened') {
      if (kioskOnline === false) gate().offline(); else gate().open();
    } else if (name === 'gate-rejected') {
      gate().reject(reasonText(d.reason));
    } else if (name === 'gate-unavailable') {
      gate().reject('cổng không phản hồi');
    }
  }

  function dispatch(name, data) {
    react(name, data);
    for (var i = 0; i < listeners.length; i++) {
      try {
        listeners[i](name, data);
      } catch (e) {
        if (window.console) console.error(e);
      }
    }
  }

  // ---- Dự phòng polling khi mất SSE (spec 8.4) ----
  var lostBanner = document.querySelector('.stream-lost');
  var pollTimer = 0;
  var lastState = null;

  function poll() {
    fetch('/gates/' + encodeURIComponent(params.gate) + '/status', { cache: 'no-store' })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (s) {
        if (!s) return;
        if (lastState === 'CLOSED' && s.state === 'OPEN' && gate()) gate().open();
        lastState = s.state;
      })
      .catch(function () { /* mock tắt: hỏi lại lần sau */ });
  }

  function startPolling() {
    if (lostBanner) lostBanner.hidden = false;
    if (pollTimer) return;
    lastState = null;
    poll();
    pollTimer = setInterval(poll, 1000);
  }

  function stopPolling() {
    if (lostBanner) lostBanner.hidden = true;
    if (pollTimer) clearInterval(pollTimer);
    pollTimer = 0;
  }

  // ---- Một EventSource cho cả trang ----
  var source = null;

  function connect() {
    source = new EventSource('/gates/stream');
    source.onopen = stopPolling;
    source.onerror = function () {
      startPolling();
      // Trình duyệt tự kết nối lại sau lỗi mạng; nhưng nếu nhận phản hồi không phải SSE (ví dụ proxy trả 502
      // khi mock tắt) thì EventSource đóng hẳn, nên tự mở lại sau 3 s.
      if (source.readyState === EventSource.CLOSED) {
        setTimeout(connect, 3000);
      }
    };
    EVENTS.forEach(function (name) {
      source.addEventListener(name, function (e) {
        var data;
        try {
          data = JSON.parse(e.data);
        } catch (err) {
          return;
        }
        dispatch(name, data);
      });
    });
  }

  // Tiêu đề theo cổng đang hiển thị (sửa DOM lúc chạy, không sửa file fragment).
  document.title = 'Cổng ' + params.gate + ' – mô phỏng';
  var title = document.getElementById('gb-title');
  if (title) title.textContent = 'Cổng ' + params.gate;
  var sub = document.querySelector('.gb .gb-sub');
  if (sub) sub.textContent = 'Kiosk ' + params.kiosk + ' · turnstile-mock';

  window.GatePage = {
    params: params,
    onEvent: function (fn) { listeners.push(fn); },
    reasonText: reasonText
  };

  connect();
})();
