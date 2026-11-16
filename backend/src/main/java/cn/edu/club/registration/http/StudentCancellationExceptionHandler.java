package cn.edu.club.registration.http;

import cn.edu.club.event.EventNotFoundException;
import cn.edu.club.registration.application.StudentCancellationService.Failure;
import java.util.LinkedHashMap;
import org.springframework.core.annotation.Order;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.*;

@Order(-20)
@RestControllerAdvice(assignableTypes=StudentCancellationController.class)
public class StudentCancellationExceptionHandler {
    @ExceptionHandler({StudentCancellationController.Invalid.class,HttpMessageNotReadableException.class})
    ResponseEntity<?> invalid(){return error(400,"INVALID_CANCELLATION_INPUT","取消请求格式不正确");}
    @ExceptionHandler({StudentCancellationController.UnsupportedMedia.class,HttpMediaTypeNotSupportedException.class})
    ResponseEntity<?> media(){return error(415,"UNSUPPORTED_MEDIA_TYPE","需要application/json请求");}
    @ExceptionHandler(Failure.class)
    ResponseEntity<?> failure(Failure ex){return error(409,ex.code,"取消未获确认，请核实本人结果");}
    @ExceptionHandler(EventNotFoundException.class)
    ResponseEntity<?> missing(){return error(404,"RESOURCE_NOT_FOUND","资源不存在");}
    @ExceptionHandler(ConcurrencyFailureException.class)
    ResponseEntity<?> busy(){return error(409,"CANCELLATION_BUSY","取消正在处理中，请确认原请求结果");}
    @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
    ResponseEntity<?> auth(){return ResponseEntity.status(401).body(java.util.Map.of("code","AUTH_REQUIRED"));}
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<?> denied(){return ResponseEntity.status(403).body(java.util.Map.of("code","ACCESS_DENIED"));}
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> internal(Exception ex){org.slf4j.LoggerFactory.getLogger(StudentCancellationExceptionHandler.class).error("取消处理异常 type={} frames={}",ex.getClass().getName(),java.util.Arrays.toString(ex.getStackTrace()));return error(500,"INTERNAL_ERROR","处理未完成，请确认原请求结果");}
    private static ResponseEntity<?> error(int status,String code,String message){
        var body=new LinkedHashMap<String,Object>();body.put("code",code);body.put("message",message);body.put("data",null);
        return ResponseEntity.status(status).body(body);
    }
}
