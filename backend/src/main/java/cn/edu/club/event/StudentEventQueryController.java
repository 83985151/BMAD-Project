package cn.edu.club.event;

import cn.edu.club.security.ResourceNotFoundException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/student/events")
public class StudentEventQueryController {
    private final StudentEventQueryService service;
    public StudentEventQueryController(StudentEventQueryService service){this.service=service;}
    @GetMapping public StudentEventQueryService.Page find(
        @RequestParam(value="keyword",required=false) String keyword,
        @RequestParam(value="page",required=false) String page,
        @RequestParam(value="size",required=false) String size) {
        return service.find(keyword,page,size);
    }
    @GetMapping("/{eventId}") public StudentEventQueryService.Detail read(@PathVariable("eventId") String eventId) {
        long id;
        try {
            if(!eventId.matches("[1-9][0-9]*")) throw new NumberFormatException();
            id=Long.parseLong(eventId);
        } catch(NumberFormatException failure) {
            throw new ResourceNotFoundException();
        }
        return service.read(id);
    }
}
