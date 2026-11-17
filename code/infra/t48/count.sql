-- T48: đếm sự kiện của một lượt chạy kiosk-sim.mjs (lọc theo employeeId của lượt đó).
--   docker compose exec -T postgres psql -U tmc -d tmc_attendance -v emp=300001 < t48/count.sql
-- Edge thứ hai (--profile edge2) có DB riêng: thay postgres bằng postgres-edge2; khi đó bảng core.* rỗng
-- (core nằm ở DB của service postgres), đếm core ở DB chính.
-- "0 trùng": rows = distinct_event_id = distinct_code_nonce. "0 mất": rows = số lượt quét của kiosk-sim.
\pset footer off
SELECT 'edge.edge_event'        AS bang, count(*) AS rows, count(DISTINCT event_id) AS distinct_event_id,
       count(DISTINCT (qr_time_step, nonce)) AS distinct_code_nonce, sum((result = 'GRANTED')::int) AS granted
  FROM edge.edge_event WHERE employee_id = :emp
UNION ALL
SELECT 'edge.outbox (tổng)', count(*), count(DISTINCT o.event_id), NULL, NULL
  FROM edge.outbox o JOIN edge.edge_event e USING (event_id) WHERE e.employee_id = :emp
UNION ALL
SELECT 'edge.outbox (chưa gửi)', count(*), count(DISTINCT o.event_id), NULL, NULL
  FROM edge.outbox o JOIN edge.edge_event e USING (event_id) WHERE e.employee_id = :emp AND o.published_at IS NULL
UNION ALL
SELECT 'core.attendance_event', count(*), count(DISTINCT event_id),
       count(DISTINCT (qr_time_step, nonce)), sum((result = 'GRANTED')::int)
  FROM core.attendance_event WHERE employee_id = :emp;
