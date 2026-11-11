package vn.edu.hcmut.tmc.shared.problem;

/** 404 với {@code type = about:blank} (danh sách slug không có not-found), ví dụ thu hồi kiosk không tồn tại. */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String detail) {
        super(detail);
    }
}
