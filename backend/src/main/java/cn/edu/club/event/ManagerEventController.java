package cn.edu.club.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manager/events")
public class ManagerEventController {
    private final EventCreationService events;
    public ManagerEventController(EventCreationService events) { this.events = events; }
    public record EventView(String eventId, String clubId, String title, String content, String location,
                            Instant startsAt, Instant deadline, int capacity, Instant createdAt,
                            String lifecycle, boolean registrationClosed, String publicCancellationReason) {
        static EventView from(EventCreationRepository.Event event) {
            return new EventView(Long.toString(event.eventId()), Long.toString(event.clubId()), event.title(), event.content(),
                event.location(), event.startsAt(), event.deadline(), event.capacity(), event.createdAt(),
                event.lifecycle(), event.registrationClosed(), event.publicCancellationReason());
        }
    }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public EventView create(@RequestBody JsonNode body) { return EventView.from(events.create(body)); }
    @GetMapping public List<EventView> list() { return events.list().stream().map(EventView::from).toList(); }
    @GetMapping("/{eventId}") public EventView read(@PathVariable("eventId") String eventId) {
        long id;
        try {
            if (!eventId.matches("[1-9][0-9]*")) throw new NumberFormatException();
            id = Long.parseLong(eventId);
        } catch (NumberFormatException failure) { throw new cn.edu.club.security.ResourceNotFoundException(); }
        return EventView.from(events.read(id));
    }
}
