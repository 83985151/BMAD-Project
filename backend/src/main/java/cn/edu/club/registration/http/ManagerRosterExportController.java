package cn.edu.club.registration.http;

import cn.edu.club.registration.application.ManagerRosterExportService;
import cn.edu.club.security.*;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manager/events/{eventId}/registrations/export")
public class ManagerRosterExportController {
    private final ManagerRosterExportService service;private final AccessAuthorizer access;
    public ManagerRosterExportController(ManagerRosterExportService service,AccessAuthorizer access){this.service=service;this.access=access;}
    public static class InvalidInput extends RuntimeException {}
    @GetMapping
    public ResponseEntity<byte[]> download(@PathVariable("eventId") String eventId,HttpServletRequest request) throws IOException {
        access.requireRole(UserRole.CLUB_MANAGER);
        long id;try{if(!eventId.matches("[1-9][0-9]*"))throw new NumberFormatException();id=Long.parseLong(eventId);}catch(NumberFormatException e){throw new InvalidInput();}
        if(!request.getParameterMap().isEmpty()||request.getInputStream().read()!=-1)throw new InvalidInput();
        var file=service.export(id);String stamp=file.evaluatedAt().replace("-","").replace(":","").replace(".","");
        String ascii="roster-"+id+"-"+stamp+".xlsx",utf8="活动名单-"+id+"-"+stamp+".xlsx";
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+ascii+"\"; filename*=UTF-8''"+URLEncoder.encode(utf8,StandardCharsets.UTF_8).replace("+","%20"))
            .header(HttpHeaders.CACHE_CONTROL,"no-store").header("X-Content-Type-Options","nosniff").contentLength(file.bytes().length).body(file.bytes());
    }
}
