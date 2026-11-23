// T50: các con số lấy từ hợp đồng API (docs/api/openapi.yaml). Đổi hợp đồng thì sửa ở đây.

/** Kiosk chờ scan-claims tối đa 800 ms rồi coi là offline (quy tắc fail-open của claimScan). */
export const KIOSK_CLAIM_TIMEOUT_MS = 800;

/** Một lô events:batch có tối đa 100 sự kiện (ingestEventBatch, lỗi batch-too-large). */
export const MAX_BATCH_EVENTS = 100;
