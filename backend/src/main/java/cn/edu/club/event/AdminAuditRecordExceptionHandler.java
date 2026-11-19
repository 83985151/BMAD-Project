package cn.edu.club.event;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = AdminAuditRecordController.class)
public class AdminAuditRecordExceptionHandler {
    @ExceptionHandler(AdminAuditRecordQueryFailure.class)
    ResponseEntity<?> invalid(AdminAuditRecordQueryFailure failure) {
        return ResponseEntity.badRequest().body(Map.of(
            "code", "INVALID_AUDIT_QUERY", "message", failure.getMessage(), "fieldErrors", failure.fields()));
    }
}
