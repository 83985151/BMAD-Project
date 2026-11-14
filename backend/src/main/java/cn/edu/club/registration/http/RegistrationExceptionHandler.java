package cn.edu.club.registration.http;

import cn.edu.club.club.ClubFailure;
import cn.edu.club.event.EventNotFoundException;
import cn.edu.club.event.EventRegistrationStateException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Arrays;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.*;

@Order(-10)
@RestControllerAdvice(assignableTypes = RegistrationController.class)
public class RegistrationExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(RegistrationExceptionHandler.class);
    @ExceptionHandler({RegistrationInput.Invalid.class, HttpMessageNotReadableException.class})
    ResponseEntity<?> invalid() {
        var body = error("INVALID_REGISTRATION_INPUT", "报名请求格式不正确");
        body.put("fieldErrors", Map.of("request", "仅允许requestId及合法首次或重报前置条件；重报须携带字符串expectedRound、expectedVersion"));
        return ResponseEntity.badRequest().body(body);
    }
    @ExceptionHandler({HttpMediaTypeNotSupportedException.class, RegistrationInput.UnsupportedMedia.class})
    ResponseEntity<?> media() { return response(415, "UNSUPPORTED_MEDIA_TYPE", "需要application/json请求"); }
    @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
    ResponseEntity<?> authentication() { return response(401, "AUTH_REQUIRED", "请先登录"); }
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<?> denied() { return response(403, "ACCESS_DENIED", "角色不足"); }
    @ExceptionHandler(EventNotFoundException.class)
    ResponseEntity<?> missing() { return response(404, "RESOURCE_NOT_FOUND", "资源不存在"); }
    @ExceptionHandler(ClubFailure.class)
    ResponseEntity<?> club(ClubFailure ex) { return response(ex.status(), ex.code(), ex.getMessage()); }
    @ExceptionHandler(EventRegistrationStateException.class)
    ResponseEntity<?> lifecycle(EventRegistrationStateException ex) {
        return switch (ex.lifecycleCode()) {
            case "PENDING_REVIEW", "REJECTED" -> response(409, "EVENT_NOT_OPEN", "活动尚未开放报名");
            default -> internal(ex);
        };
    }
    @ExceptionHandler(ConcurrencyFailureException.class)
    ResponseEntity<?> busy() { return response(409, "REGISTRATION_BUSY", "报名正被更新，请先确认本人结果"); }
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> internal(Exception ex) {
        // 只记录诊断标识、异常类型及代码栈；异常message/SQL参数可能携带敏感值，不写日志。
        String diagnosticId = UUID.randomUUID().toString();
        Throwable cause = ex;
        for (int depth = 0; cause != null && depth < 4; depth++, cause = cause.getCause()) {
            LOG.error("报名HTTP处理失败 diagnosticId={} depth={} type={} frames={}", diagnosticId, depth,
                cause.getClass().getName(), Arrays.toString(cause.getStackTrace()));
        }
        return response(500, "INTERNAL_ERROR", "处理未完成，请确认本人结果");
    }
    private static ResponseEntity<?> response(int status, String code, String message) {
        return ResponseEntity.status(status).body(error(code, message));
    }
    private static Map<String, Object> error(String code, String message) {
        var body = new LinkedHashMap<String, Object>();
        body.put("code", code); body.put("data", null); body.put("message", message); return body;
    }
}
