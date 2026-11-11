package cn.edu.club.event;

import com.fasterxml.jackson.databind.JsonNode;
import cn.edu.club.security.ResourceNotFoundException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manager/events/{eventId}/capacity")
public class EventCapacityController {
    private final EventCapacityService service;
    public EventCapacityController(EventCapacityService service) { this.service = service; }
    @GetMapping public EventCapacityService.Snapshot read(@PathVariable("eventId") String eventId) { return service.read(id(eventId)); }
    @PatchMapping public EventCapacityService.Snapshot adjust(@PathVariable("eventId") String eventId, @RequestBody JsonNode body,
            @RequestHeader(value="If-Match", required=false) String token) {
        return service.adjust(id(eventId), body, token);
    }
    private static long id(String value) {
        try { if (!value.matches("[1-9][0-9]*")) throw new NumberFormatException(); return Long.parseLong(value); }
        catch (NumberFormatException failure) { throw new ResourceNotFoundException(); }
    }
}
