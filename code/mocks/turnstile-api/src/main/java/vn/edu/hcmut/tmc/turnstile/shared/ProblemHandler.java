package vn.edu.hcmut.tmc.turnstile.shared;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Nơi duy nhất đổi exception thành RFC 9457 ProblemDetail ({@code application/problem+json}). Cách log
 * theo spec mục 12a: lỗi đầu vào không log trên DEBUG; lỗi bất ngờ log ERROR kèm stack và trả 500 chung
 * chung, không lộ message nội bộ.
 */
@RestControllerAdvice
public class ProblemHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemHandler.class);

    @ExceptionHandler(ValidationFailedException.class)
    ResponseEntity<ProblemDetail> handleValidation(ValidationFailedException ex) {
        log.debug("400 validation-failed: {}", ex.getMessage());
        return respond(problem(ProblemTypes.VALIDATION_FAILED, ex.getMessage()));
    }

    @ExceptionHandler(GateUnavailableException.class)
    ResponseEntity<ProblemDetail> handleGateUnavailable(GateUnavailableException ex) {
        return respond(problem(ProblemTypes.GATE_UNAVAILABLE, ex.getMessage()));
    }

    /**
     * Bug: 500 chung chung. {@link AsyncRequestNotUsableException} (client SSE đã đóng) được ném lại, vì ghi
     * body lỗi vào một kết nối đã chết chỉ sinh thêm lỗi.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) throws Exception {
        if (ex instanceof AsyncRequestNotUsableException) {
            throw ex;
        }
        log.error("lỗi bất ngờ", ex);
        return respond(ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Lỗi nội bộ của turnstile-mock."));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return ResponseEntity.badRequest()
                .body(problem(ProblemTypes.VALIDATION_FAILED, "Body không đọc được (JSON sai)."));
    }

    /** ProblemDetail với type/title/status lấy từ {@link ProblemTypes}. */
    public static ProblemDetail problem(String slug, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(ProblemTypes.status(slug), detail);
        pd.setType(ProblemTypes.uri(slug));
        pd.setTitle(ProblemTypes.title(slug));
        return pd;
    }

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail pd) {
        return ResponseEntity.status(pd.getStatus()).body(pd);
    }
}
