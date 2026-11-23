-- T50: đối chiếu số sự kiện của một kịch bản (lọc theo dải employeeId, xem lib/scenarios.js).
--   docker compose -p tmc-t50 exec -T postgres psql -U tmc -d tmc_attendance -v lo=510001 -v hi=510800 < t50/count.sql
-- DB `postgres` chứa edge BD và core; edge LA (postgres-edge2) có DB riêng, ở đó bảng core.* rỗng.
--
-- Trong một kịch bản mỗi nhân viên quét đúng một lần, nên:
--   "0 mất":  rows = số lượt quét k6 báo thành công (edge) và core.rows = tổng edge BD + edge LA;
--   "0 trùng": rows = distinct_employees (event_id đã UNIQUE nên không dùng để kiểm trùng được).
-- Truy vấn đối chiếu chạy tay trên vài nghìn dòng: edge.edge_event không có index theo employee_id nên quét
-- tuần tự; core.attendance_event có index (employee_id, scanned_at) nhưng bảng nhỏ thì planner vẫn chọn quét
-- tuần tự (đã xem EXPLAIN). Cả hai đều rẻ ở cỡ dữ liệu này, không cần thêm index cho T50.
\pset footer off

SELECT 'edge.edge_event' AS bang, count(*) AS rows, count(DISTINCT employee_id) AS distinct_employees,
       count(*) FILTER (WHERE recorded_offline) AS recorded_offline,
       min(received_at) AS first_received, max(received_at) AS last_received
  FROM edge.edge_event
 WHERE employee_id BETWEEN :lo AND :hi
UNION ALL
SELECT 'edge.outbox chưa gửi', count(*), NULL, NULL, NULL, NULL
  FROM edge.outbox o
  JOIN edge.edge_event e USING (event_id)
 WHERE e.employee_id BETWEEN :lo AND :hi AND o.published_at IS NULL
UNION ALL
SELECT 'core.attendance_event', count(*), count(DISTINCT employee_id),
       count(*) FILTER (WHERE recorded_offline),
       min(received_at), max(received_at)
  FROM core.attendance_event
 WHERE employee_id BETWEEN :lo AND :hi;

-- Độ trễ từ lúc quét tới lúc core ghi (ms), chỉ sự kiện online: gồm scan-claims, events:batch, relay outbox
-- (chu kỳ 2 s), RabbitMQ và consumer ở core. Sự kiện offline có scannedAt trong quá khứ nên không tính.
SELECT count(*) AS online_events,
       round(percentile_cont(0.50) WITHIN GROUP (ORDER BY latency_ms)) AS p50_ms,
       round(percentile_cont(0.95) WITHIN GROUP (ORDER BY latency_ms)) AS p95_ms,
       round(max(latency_ms)) AS max_ms
  FROM (SELECT extract(epoch FROM received_at - scanned_at) * 1000 AS latency_ms
          FROM core.attendance_event
         WHERE employee_id BETWEEN :lo AND :hi AND NOT recorded_offline) AS scan_to_core;
