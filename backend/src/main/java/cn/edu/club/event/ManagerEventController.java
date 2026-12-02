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
    private final PendingEventEditService editor;
    private final EventReviewService reviewer;
    private final RejectedEventResubmitService resubmitter;
    public ManagerEventController(EventCreationService events, PendingEventEditService editor, EventReviewService reviewer, RejectedEventResubmitService resubmitter) { this.events = events; this.editor = editor; this.reviewer=reviewer; this.resubmitter=resubmitter; }
    public record EventView(String eventId, String clubId, String title, String content, String location,
                            Instant startsAt, Instant deadline, int capacity, Instant createdAt,
                            String lifecycle, boolean registrationClosed, String publicCancellationReason, String editToken,
                            Instant registrationStartsAt) {
        static EventView from(EventCreationRepository.Event event) {
            return new EventView(Long.toString(event.eventId()), Long.toString(event.clubId()), event.title(), event.content(),
                event.location(), event.startsAt(), event.deadline(), event.capacity(), event.createdAt(),
                event.lifecycle(), event.registrationClosed(), event.publicCancellationReason(), PendingEventEditService.editToken(event),
                event.registrationStartsAt());
        }
    }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public EventView create(@RequestBody JsonNode body) { return EventView.from(events.create(body)); }
    @GetMapping public List<EventView> list() { return events.list().stream().map(EventView::from).toList(); }
    @GetMapping("/{eventId}") public EventView read(@PathVariable("eventId") String eventId) {
        return EventView.from(events.read(parseId(eventId)));
    }
    @PutMapping("/{eventId}") public EventView edit(@PathVariable("eventId") String eventId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody JsonNode body) {
        return EventView.from(editor.edit(parseId(eventId), body, ifMatch));
    }
    @GetMapping("/{eventId}/review-result") public EventReviewService.ManagerResult result(@PathVariable("eventId") String eventId) {
        return reviewer.managerResult(parseId(eventId));
    }
    @PostMapping("/{eventId}/resubmit") public EventView resubmit(@PathVariable("eventId") String eventId,
            @RequestHeader(value="If-Match",required=false) String token,@RequestBody JsonNode body) {
        return EventView.from(resubmitter.resubmit(parseId(eventId),body,token));
    }
    static long parseId(String eventId) {
        long id;
        try {
            if (!eventId.matches("[1-9][0-9]*")) throw new NumberFormatException();
            id = Long.parseLong(eventId);
        } catch (NumberFormatException failure) { throw new cn.edu.club.security.ResourceNotFoundException(); }
        return id;
    }
}
