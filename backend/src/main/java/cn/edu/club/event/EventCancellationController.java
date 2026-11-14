package cn.edu.club.event;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/event-cancellations")
public class EventCancellationController {
    private final EventCancellationService service;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;
    private final cn.edu.club.security.AccessAuthorizer access;
    public EventCancellationController(EventCancellationService service,com.fasterxml.jackson.databind.ObjectMapper mapper,cn.edu.club.security.AccessAuthorizer access){this.service=service;this.mapper=mapper;this.access=access;}
    @GetMapping public List<ManagerEventController.EventView> published(@RequestParam(value="afterId",defaultValue="0") String afterId) {
        try {
            if(!afterId.matches("0|[1-9][0-9]*"))throw new NumberFormatException();
            return service.published(Long.parseLong(afterId));
        }catch(NumberFormatException e){throw EventCreationInput.invalid("afterId","分页游标须为非负整数");}
    }
    @GetMapping("/{eventId}") public EventCancellationService.Detail read(@PathVariable("eventId") String id){return service.read(ManagerEventController.parseId(id));}
    @PostMapping("/{eventId}/cancel") public EventCancellationService.Detail cancel(@PathVariable("eventId") String id,
        @RequestHeader(value="If-Match",required=false) String token,@RequestBody String body){
        access.requireRole(cn.edu.club.security.UserRole.ADMIN);
        try {
            JsonNode input=mapper.reader().with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readTree(body);
            return service.cancel(ManagerEventController.parseId(id),input,token);
        }catch(com.fasterxml.jackson.core.JsonProcessingException e){throw EventCreationInput.invalid("request","请求格式不正确，不能包含重复字段或额外JSON值");}
    }
}
