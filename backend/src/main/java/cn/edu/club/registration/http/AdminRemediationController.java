package cn.edu.club.registration.http;
import cn.edu.club.registration.application.AdminRemediationService;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import cn.edu.club.security.*;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/admin/events/{eventId}/registrations")
public class AdminRemediationController {
 private static final ObjectMapper JSON=new ObjectMapper(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());
 private final AccessAuthorizer access;private final AdminRemediationService service;
 public AdminRemediationController(AccessAuthorizer access,AdminRemediationService service){this.access=access;this.service=service;}
 @GetMapping public ResponseEntity<?> read(@PathVariable("eventId") String eventId,HttpServletRequest request)throws Exception{access.requireRole(UserRole.ADMIN);for(var e:request.getParameterMap().entrySet())if(!Set.of("view","after").contains(e.getKey())||e.getValue().length!=1)throw invalid();if(request.getInputStream().read()!=-1)throw invalid();String view=Optional.ofNullable(request.getParameter("view")).orElse("effective");if(!Set.of("effective","waitlisted","history").contains(view))throw invalid();String after=request.getParameter("after");return ResponseEntity.ok().header("Cache-Control","no-store").body(service.read(positive(eventId),view,after==null?0:positive(after)));}
 @PostMapping("/{registrationId}/remediations") public ResponseEntity<?> cancel(@PathVariable("eventId") String eventId,@PathVariable("registrationId") String registrationId,@RequestBody(required=false) byte[] bytes,HttpServletRequest request){var actor=access.requireRole(UserRole.ADMIN);if(bytes==null)throw invalid();if(!request.getParameterMap().isEmpty()||request.getContentType()==null||!jsonMedia(request.getContentType()))throw invalid();try(var parser=JSON.createParser(bytes)){JsonNode body=JSON.readTree(parser);if(body==null||!body.isObject()||parser.nextToken()!=null||body.size()!=6)throw invalid();for(String key:List.of("requestId","expectedRound","expectedVersion","action","abnormalType","reason"))if(!body.has(key)||!body.get(key).isTextual())throw invalid();String requestId=body.get("requestId").textValue();JdbcRegistrationRepository.requestBytes(requestId);String reason=body.get("reason").textValue().strip();if(reason.codePointCount(0,reason.length())<1||reason.codePointCount(0,reason.length())>1000||!body.get("action").textValue().equals("ADMIN_CANCEL")||!body.get("abnormalType").textValue().equals("MANUAL_POLICY_VIOLATION"))throw invalid();long version=positive(body.get("expectedVersion").textValue());if(version==Long.MAX_VALUE)throw invalid();return ResponseEntity.ok().header("Cache-Control","no-store").body(service.cancel(actor.userId(),positive(eventId),positive(registrationId),new AdminRemediationService.Command(requestId,positive(body.get("expectedRound").textValue()),version,"ADMIN_CANCEL","MANUAL_POLICY_VIOLATION",reason)));}catch(java.io.IOException|IllegalArgumentException failure){throw invalid();}}
 private static boolean jsonMedia(String raw){try{var media=org.springframework.http.MediaType.parseMediaType(raw);return media.getType().equalsIgnoreCase("application")&&media.getSubtype().equalsIgnoreCase("json");}catch(IllegalArgumentException failure){return false;}}
 private static long positive(String value){try{if(value==null||!value.matches("[1-9][0-9]*"))throw invalid();return Long.parseLong(value);}catch(NumberFormatException failure){throw invalid();}}
 private static AdminRemediationService.Failure invalid(){return new AdminRemediationService.Failure("INVALID_REMEDIATION_INPUT",400);}
 @ExceptionHandler(AdminRemediationService.Failure.class) public ResponseEntity<?> failure(AdminRemediationService.Failure failure){return ResponseEntity.status(failure.status).header("Cache-Control","no-store").body(Map.of("code",failure.code,"message","管理员处置未完成，请核实当前结果。"));}
}
