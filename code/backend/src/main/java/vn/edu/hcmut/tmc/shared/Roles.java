package vn.edu.hcmut.tmc.shared;

/** Vai trò người dùng (tech-stack 2.7). Spring Security lưu dưới dạng authority {@code ROLE_<tên>}. */
public final class Roles {

    public static final String EMPLOYEE = "EMPLOYEE";
    public static final String GUARD = "GUARD";
    public static final String ADMIN = "ADMIN";
    /** Vai trò kỹ thuật gán cho request kiosk đã qua bộ lọc X-Kiosk-Key. */
    public static final String KIOSK = "KIOSK";

    private Roles() {
    }
}
