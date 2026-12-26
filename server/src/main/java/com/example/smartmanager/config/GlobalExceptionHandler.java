package com.example.smartmanager.config;

import com.example.smartmanager.plans.PlanQuotaExceededException;
import com.example.smartmanager.plans.PlanUpgradeRequiredException;
import jakarta.persistence.OptimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> handleResponseStatus(ResponseStatusException exc) {
        String message = exc.getReason() != null ? exc.getReason() : exc.getMessage();
        return ResponseEntity.status(exc.getStatusCode())
                .body(Map.of("error", message != null ? message : "Yêu cầu bị từ chối."));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleValidationException(MethodArgumentNotValidException exc) {
        String message = exc.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getDefaultMessage() != null ? fe.getDefaultMessage() : fe.getField() + " không hợp lệ")
                .collect(Collectors.joining("; "));
        if (message.isBlank()) {
            message = "Dữ liệu đầu vào không hợp lệ.";
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", message));
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<?> handleBadRequestPayload(Exception exc) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", "Định dạng dữ liệu yêu cầu không hợp lệ."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<?> handleMaxSizeException(MaxUploadSizeExceededException exc) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", "Kích thước tệp tin quá lớn! Dung lượng tối đa cho phép là 50MB."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleIllegalArgument(IllegalArgumentException exc) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", exc.getMessage() != null ? exc.getMessage() : "Tham số không hợp lệ."));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<?> handleNotFound(NoSuchElementException exc) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", exc.getMessage() != null ? exc.getMessage() : "Không tìm thấy tài nguyên."));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<?> handleMethodNotSupported(HttpRequestMethodNotSupportedException exc) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(Map.of("error", "Phương thức HTTP không được hỗ trợ cho đường dẫn này."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<?> handleNoResource(NoResourceFoundException exc) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Đường dẫn API không tồn tại."));
    }

    @ExceptionHandler(PlanUpgradeRequiredException.class)
    public ResponseEntity<?> handlePlanUpgradeRequired(PlanUpgradeRequiredException exc) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of(
                        "code", "PLAN_UPGRADE_REQUIRED",
                        "requiredPlan", exc.getRequiredPlan(),
                        "feature", exc.getFeature(),
                        "error", exc.getMessage() != null ? exc.getMessage() : "Tính năng yêu cầu nâng cấp gói dịch vụ."
                ));
    }

    @ExceptionHandler(PlanQuotaExceededException.class)
    public ResponseEntity<?> handlePlanQuotaExceeded(PlanQuotaExceededException exc) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Map.of(
                        "code", "PLAN_QUOTA_EXCEEDED",
                        "plan", exc.getPlan(),
                        "feature", exc.getFeature(),
                        "limit", exc.getLimit(),
                        "used", exc.getUsed(),
                        "error", exc.getMessage() != null ? exc.getMessage() : "Đã vượt giới hạn lượt sử dụng trong ngày của gói hiện tại."
                ));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<?> handleAccessDenied(AccessDeniedException exc) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error", "Bạn không có quyền truy cập tài nguyên này."));
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<?> handleOptimisticLock(Exception exc) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "Dữ liệu đã được cập nhật bởi người dùng khác. Vui lòng tải lại và thử lại."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleGeneralException(Exception exc) {
        log.error("Unhandled server exception: {}", exc.getMessage(), exc);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau."));
    }
}
