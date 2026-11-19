package cn.edu.club.event;

import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/events")
public class AdminGlobalEventController {
    private final AdminGlobalEventService service;
    public AdminGlobalEventController(AdminGlobalEventService service) { this.service = service; }

    @GetMapping
    public List<AdminGlobalEventService.Summary> find(
        @RequestParam(value="keyword", required=false) String keyword,
        @RequestParam(value="clubId", required=false) String clubId,
        @RequestParam(value="lifecycle", required=false) String lifecycle,
        @RequestParam(value="registrationClosed", required=false) String registrationClosed,
        @RequestParam(value="afterId", required=false) String afterId) {
        return service.find(keyword, clubId, lifecycle, registrationClosed, afterId);
    }

    @GetMapping("/{eventId}")
    public AdminGlobalEventService.Detail read(@PathVariable("eventId") String eventId) {
        return service.read(eventId);
    }
}
