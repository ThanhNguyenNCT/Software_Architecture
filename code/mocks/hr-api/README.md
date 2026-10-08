# Mock HR/Payroll API

Giả lập hệ thống HR/Payroll có sẵn của TMC, nhận dữ liệu chấm công hằng tháng. Chỉ dùng cho demo.

## API dự kiến

| Method | Path | Mô tả |
|---|---|---|
| `POST` | `/attendance/monthly` | Nhận dữ liệu chấm công của 1 tháng (idempotent theo `period` + `batchId`) |
| `GET` | `/attendance/monthly/{period}` | Xem dữ liệu đã nhận để đối soát |
