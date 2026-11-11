package cn.edu.club.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.DeserializationFeature;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manager/events/{eventId}/registration-closure")
public class EventRegistrationClosureController {
    private final EventRegistrationClosureService closure;
    private final ObjectReader requestReader;
    public EventRegistrationClosureController(EventRegistrationClosureService closure, ObjectMapper mapper) {
        this.closure=closure;
        this.requestReader=mapper.readerFor(JsonNode.class).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }
    @GetMapping public EventRegistrationClosureService.Result read(@PathVariable("eventId") String eventId) {
        return closure.read(ManagerEventController.parseId(eventId));
    }
    @PostMapping public EventRegistrationClosureService.Result close(@PathVariable("eventId") String eventId,
            @RequestHeader(value="If-Match",required=false) String token,@RequestBody String rawBody) {
        JsonNode body;
        try { body=requestReader.readValue(rawBody); }
        catch(com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw EventCreationInput.invalid("request","请求格式不正确");
        }
        return closure.close(ManagerEventController.parseId(eventId),body,token);
    }
}
