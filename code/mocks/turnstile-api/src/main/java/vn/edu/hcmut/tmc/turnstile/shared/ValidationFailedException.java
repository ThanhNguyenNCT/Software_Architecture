package vn.edu.hcmut.tmc.turnstile.shared;

/** Đầu vào sai hợp đồng; trả 400 {@code validation-failed}, {@code detail} là message (tiếng Việt). */
public class ValidationFailedException extends RuntimeException {

    public ValidationFailedException(String detail) {
        super(detail, null, false, false);
    }
}
