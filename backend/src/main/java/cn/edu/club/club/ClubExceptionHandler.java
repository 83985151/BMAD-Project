package cn.edu.club.club;

import java.util.Map;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = ClubAdminController.class)
public class ClubExceptionHandler {
    @ExceptionHandler(ClubFailure.class)
    public ResponseEntity<?> failure(ClubFailure failure) { return ResponseEntity.status(failure.status()).body(Map.of("code", failure.code(), "message", failure.getMessage())); }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> malformed() { return ResponseEntity.badRequest().body(Map.of("code", "INVALID_CLUB_INPUT", "message", "请求格式不正确")); }
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<?> conflict() { return ResponseEntity.status(409).body(Map.of("code", "CLUB_CONFLICT", "message", "数据正被更新，请刷新后重试")); }
}
