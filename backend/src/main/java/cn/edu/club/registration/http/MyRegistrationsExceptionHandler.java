package cn.edu.club.registration.http;

import cn.edu.club.security.ResourceNotFoundException;
import java.util.LinkedHashMap;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.annotation.*;

@Order(-20)
@RestControllerAdvice(assignableTypes=MyRegistrationsController.class)
public class MyRegistrationsExceptionHandler {
    @ExceptionHandler(MyRegistrationsController.InvalidQuery.class)
    ResponseEntity<?> invalid(){return error(400,"INVALID_REGISTRATION_QUERY","查询参数不正确");}
    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<?> missing(){return error(404,"RESOURCE_NOT_FOUND","资源不存在");}
    @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
    ResponseEntity<?> authentication(){return error(401,"AUTH_REQUIRED","请先登录");}
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<?> denied(){return error(403,"ACCESS_DENIED","角色不足");}
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> internal(){return error(500,"INTERNAL_ERROR","查询暂时不可用，请稍后重试");}
    private static ResponseEntity<?> error(int status,String code,String message){
        var body=new LinkedHashMap<String,Object>();body.put("code",code);body.put("message",message);body.put("data",null);
        return ResponseEntity.status(status).body(body);
    }
}
