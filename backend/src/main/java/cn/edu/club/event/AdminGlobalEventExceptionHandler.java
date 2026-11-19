package cn.edu.club.event;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = AdminGlobalEventController.class)
public class AdminGlobalEventExceptionHandler {
    @ExceptionHandler(AdminGlobalEventQueryFailure.class)
    ResponseEntity<?> invalid(AdminGlobalEventQueryFailure failure) {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_EVENT_INPUT", "message", failure.getMessage(), "fieldErrors", failure.fields()));
    }
}
