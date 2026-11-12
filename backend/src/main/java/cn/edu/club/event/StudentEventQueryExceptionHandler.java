package cn.edu.club.event;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes=StudentEventQueryController.class)
public class StudentEventQueryExceptionHandler {
    @ExceptionHandler(StudentEventQueryFailure.class)
    ResponseEntity<?> invalid(StudentEventQueryFailure failure) {
        return ResponseEntity.badRequest().body(Map.of("code","INVALID_EVENT_QUERY","message",failure.getMessage(),"fieldErrors",failure.fields()));
    }
}
