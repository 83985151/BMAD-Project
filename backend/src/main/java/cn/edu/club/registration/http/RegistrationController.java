package cn.edu.club.registration.http;

import cn.edu.club.registration.application.RegistrationHttpService;
import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events/{eventId}/registrations")
public class RegistrationController {
    private final AccessAuthorizer access;
    private final RegistrationHttpService service;
    public RegistrationController(AccessAuthorizer access, RegistrationHttpService service) {
        this.access = access; this.service = service;
    }
    @PostMapping(produces = "application/json")
    public ResponseEntity<?> register(@PathVariable("eventId") String eventId, @RequestBody byte[] body, HttpServletRequest request) {
        var current = access.requireRole(UserRole.STUDENT);
        // 在本端点处理媒体类型，避免映射匹配阶段的415绕过局部公开错误包络。
        try {
            var media = org.springframework.http.MediaType.parseMediaType(request.getContentType() == null ? "" : request.getContentType());
            if (!"application".equalsIgnoreCase(media.getType()) || !"json".equalsIgnoreCase(media.getSubtype()))
                throw new RegistrationInput.UnsupportedMedia();
        } catch (org.springframework.http.InvalidMediaTypeException ex) { throw new RegistrationInput.UnsupportedMedia(); }
        noParameters(request);
        long id = RegistrationInput.eventId(eventId);
        var input = RegistrationInput.request(body); // 完整校验后才进入外层事务。
        var result = service.register(current.userId(), id, input);
        var response = ResponseEntity.status(result.status());
        if (result.status() == 201) response.location(URI.create("/api/events/" + id + "/registrations/me"));
        return response.body(body(result));
    }
    @GetMapping(value = "/me", produces = "application/json")
    public ResponseEntity<?> current(@PathVariable("eventId") String eventId, HttpServletRequest request) throws IOException {
        var current = access.requireRole(UserRole.STUDENT);
        noParameters(request);
        if (request.getInputStream().read() != -1) throw new RegistrationInput.Invalid();
        return ResponseEntity.ok(body(service.current(current.userId(), RegistrationInput.eventId(eventId))));
    }
    private static void noParameters(HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) throw new RegistrationInput.Invalid();
    }
    private static Map<String, Object> body(RegistrationHttpService.Reply reply) {
        var body = new LinkedHashMap<String, Object>();
        body.put("code", reply.code()); body.put("data", reply.data());
        if (reply.status() >= 400) body.put("message", "报名未新增，请核实当前结果");
        if (!reply.conflicts().isEmpty()) body.put("conflicts", reply.conflicts());
        return body;
    }
}
