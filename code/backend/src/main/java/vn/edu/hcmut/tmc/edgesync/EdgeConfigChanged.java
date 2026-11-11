package vn.edu.hcmut.tmc.edgesync;

/**
 * Sự kiện Spring trong core: dữ liệu edge cần đã đổi (thu hồi kiosk, xoay khóa, khóa nhân viên).
 * Publish trong giao dịch của thao tác; ảnh chụp mới được gửi sau khi giao dịch commit.
 */
public record EdgeConfigChanged(String reason) {
}
