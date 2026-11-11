package cn.edu.club.event;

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
}
