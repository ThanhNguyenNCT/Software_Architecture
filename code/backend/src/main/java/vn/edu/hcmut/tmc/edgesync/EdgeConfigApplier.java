package vn.edu.hcmut.tmc.edgesync;

/**
 * Phía edge: module ghi phần của mình từ ảnh chụp vào bảng bản sao trong schema {@code edge}.
 * Chạy trong giao dịch chung của lần áp ảnh chụp. Bean cài interface này gắn {@code @Profile(Profiles.EDGE)}.
 */
public interface EdgeConfigApplier {

    void apply(EdgeConfigSnapshot snapshot);
}
