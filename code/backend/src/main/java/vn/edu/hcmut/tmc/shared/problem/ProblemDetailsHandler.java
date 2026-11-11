package vn.edu.hcmut.tmc.shared.problem;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Nơi duy nhất đổi exception thành RFC 9457 ProblemDetail. Bộ lọc security cũng đẩy lỗi về đây
 * (qua {@code HandlerExceptionResolver}) để kiosk và web portal luôn nhận cùng một định dạng.
 */
@RestControllerAdvice
public class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ProblemException.class)
    ResponseEntity<ProblemDetail> handleProblem(ProblemException ex) {
        ProblemDetail pd = problem(ex.slug(), ex.getMessage());
        ex.properties().forEach(pd::setProperty);
        return respond(pd);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException ex) {
        return respond(ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage()));
    }

    /** Khung T40: use case chưa hiện thực ném UnsupportedOperationException("T42") ... và trả 501. */
    @ExceptionHandler(UnsupportedOperationException.class)
    ResponseEntity<ProblemDetail> handleNotImplemented(UnsupportedOperationException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_IMPLEMENTED,
                "Chưa hiện thực" + (ex.getMessage() == null ? "" : " (" + ex.getMessage() + ")"));
        return respond(pd);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleUnauthenticated(AuthenticationException ex) {
        return respond(problem(ProblemTypes.UNAUTHENTICATED, "Cần đăng nhập."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handleForbidden(AccessDeniedException ex) {
        return respond(problem(ProblemTypes.FORBIDDEN, "Không đủ quyền."));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", String.valueOf(e.getDefaultMessage())))
                .toList();
        ProblemDetail pd = problem(ProblemTypes.VALIDATION_FAILED, "Có " + errors.size() + " trường sai.");
        pd.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(pd);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(e -> Map.of("field", String.valueOf(r.getMethodParameter().getParameterName()),
                                "message", String.valueOf(e.getDefaultMessage()))))
                .toList();
        ProblemDetail pd = problem(ProblemTypes.VALIDATION_FAILED, "Có " + errors.size() + " trường sai.");
        pd.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(pd);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return ResponseEntity.badRequest()
                .body(problem(ProblemTypes.VALIDATION_FAILED, "Body không đọc được (JSON sai hoặc sai kiểu)."));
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
