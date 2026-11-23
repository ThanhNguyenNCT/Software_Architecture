-- T50: đối chiếu số sự kiện của một kịch bản (lọc theo dải employeeId, xem lib/scenarios.js).
--   ./run.sh count bd 510001 510800      (bd: DB `postgres` chứa edge BD và core; la: DB riêng của edge LA)
-- Ở DB của edge LA các bảng core.* rỗng: số của core luôn đọc ở `bd`.
--
-- Trong một kịch bản mỗi nhân viên quét đúng một lần, nên:
--   "0 mất":  edge.rows = events_accepted của k6, outbox chưa gửi = 0, core.rows = edge BD + edge LA;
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

-- Độ trễ (ms), hai đại lượng khác nhau:
--   edge → core: từ lúc edge ghi outbox tới lúc core ghi sự kiện = relay outbox (chu kỳ 2 s), RabbitMQ, consumer.
--     Cần edge và core chung DB nên chỉ có ở `bd`; tính cả sự kiện offline (S4).
--   quét → core: từ lúc k6 quét tới lúc core ghi = thêm scan-claims và events:batch. Chỉ sự kiện online (sự kiện
--     offline có scannedAt trong quá khứ). Đọc ở `bd` cho cả hai nhà máy vì core nằm ở đó.
SELECT 'edge → core' AS do_tre, count(*) AS events,
       round(percentile_cont(0.50) WITHIN GROUP (ORDER BY latency_ms)) AS p50_ms,
       round(percentile_cont(0.95) WITHIN GROUP (ORDER BY latency_ms)) AS p95_ms,
       round(max(latency_ms)) AS max_ms
  FROM (SELECT extract(epoch FROM c.received_at - o.created_at) * 1000 AS latency_ms
          FROM core.attendance_event c
          JOIN edge.outbox o USING (event_id)
         WHERE c.employee_id BETWEEN :lo AND :hi) AS edge_to_core
UNION ALL
SELECT 'quét → core', count(*),
       round(percentile_cont(0.50) WITHIN GROUP (ORDER BY latency_ms)),
       round(percentile_cont(0.95) WITHIN GROUP (ORDER BY latency_ms)),
       round(max(latency_ms))
  FROM (SELECT extract(epoch FROM received_at - scanned_at) * 1000 AS latency_ms
          FROM core.attendance_event
         WHERE employee_id BETWEEN :lo AND :hi AND NOT recorded_offline) AS scan_to_core;
