package cn.edu.club.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/event-reviews")
public class AdminEventReviewController {
    private final EventReviewService reviews;
    public AdminEventReviewController(EventReviewService reviews) { this.reviews=reviews; }
    @GetMapping public List<ManagerEventController.EventView> queue(@RequestParam(value="afterId",defaultValue="0") String afterId) {
        long cursor;
        try { if(!afterId.matches("0|[1-9][0-9]*")) throw new NumberFormatException(); cursor=Long.parseLong(afterId); }
        catch(NumberFormatException e) { throw EventCreationInput.invalid("afterId","分页游标须为非负整数"); }
        return reviews.queue(cursor);
    }
    @GetMapping("/{eventId}") public EventReviewService.Detail read(@PathVariable("eventId") String eventId) { return reviews.read(ManagerEventController.parseId(eventId)); }
    @PostMapping("/{eventId}/approve") public EventReviewService.Detail approve(@PathVariable("eventId") String eventId,
        @RequestHeader(value="If-Match",required=false) String token,@RequestBody JsonNode body) {
        return reviews.review(ManagerEventController.parseId(eventId),true,body,token);
    }
    @PostMapping("/{eventId}/reject") public EventReviewService.Detail reject(@PathVariable("eventId") String eventId,
        @RequestHeader(value="If-Match",required=false) String token,@RequestBody JsonNode body) {
        return reviews.review(ManagerEventController.parseId(eventId),false,body,token);
    }
}
