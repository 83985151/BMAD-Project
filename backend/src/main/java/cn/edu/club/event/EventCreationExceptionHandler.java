package cn.edu.club.event;

import cn.edu.club.club.ClubFailure;
import java.util.Map;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = {ManagerEventController.class, AdminEventReviewController.class, EventRegistrationClosureController.class, EventCancellationController.class})
public class EventCreationExceptionHandler {
    @ExceptionHandler(EventCancellationFailure.class)
    public ResponseEntity<?> cancellation(EventCancellationFailure failure) {
        return ResponseEntity.status(409).body(Map.of("code",failure.code(),"message",failure.getMessage()));
    }
    @ExceptionHandler(PendingEventConflict.class)
    public ResponseEntity<?> stale(PendingEventConflict failure) {
        return ResponseEntity.status(409).body(Map.of("code", "EVENT_CONFLICT", "message", failure.getMessage()));
    }
    @ExceptionHandler(EventInputFailure.class)
    public ResponseEntity<?> invalid(EventInputFailure failure) {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_EVENT_INPUT", "message", failure.getMessage(), "fieldErrors", failure.fields()));
    }
    @ExceptionHandler(ClubFailure.class)
    public ResponseEntity<?> club(ClubFailure failure) {
        return ResponseEntity.status(failure.status()).body(Map.of("code", failure.code(), "message", failure.getMessage()));
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> malformed() { return ResponseEntity.badRequest().body(Map.of("code", "INVALID_EVENT_INPUT", "message", "请求格式不正确", "fieldErrors", Map.of("request", "请求格式不正确"))); }
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<?> conflict() { return ResponseEntity.status(409).body(Map.of("code", "EVENT_CONFLICT", "message", "数据正被更新，请先核实活动最新结果后再提交")); }
}
