/**
 * Đồng bộ cấu hình core -> edge (chiều ngược của ADR-07).
 *
 * <p>Core gom một ảnh chụp đầy đủ ({@link vn.edu.hcmut.tmc.edgesync.EdgeConfigSnapshot}: public key,
 * kiosk, nhân viên bị thu hồi) rồi publish lên exchange fanout. Mỗi edge có một queue durable chỉ giữ
 * message mới nhất, nên edge tắt lâu bật lại vẫn nhận đúng bản cuối. Edge áp ảnh chụp trong một giao
 * dịch, bỏ qua bản cùng epoch mà version không mới hơn. Epoch khác (database core tạo lại) thì luôn áp.
 *
 * <p>Module này chỉ vận chuyển. Phần dữ liệu nào do module sở hữu dữ liệu đó tự lo: phía core cài
 * {@link vn.edu.hcmut.tmc.edgesync.EdgeConfigContributor}, phía edge cài
 * {@link vn.edu.hcmut.tmc.edgesync.EdgeConfigApplier}. Thêm loại dữ liệu mới không phải sửa module này.
 */
package vn.edu.hcmut.tmc.edgesync;
