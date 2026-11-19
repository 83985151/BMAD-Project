package cn.edu.club.event;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/audit-records")
public class AdminAuditRecordController {
    private final AdminAuditRecordService service;

    public AdminAuditRecordController(AdminAuditRecordService service) { this.service = service; }

    @GetMapping
    public AdminAuditRecordService.Page find(
        @RequestParam(value = "objectType", required = false) String objectType,
        @RequestParam(value = "objectId", required = false) String objectId,
        @RequestParam(value = "action", required = false) String action,
        @RequestParam(value = "actorUserId", required = false) String actorUserId,
        @RequestParam(value = "from", required = false) String from,
        @RequestParam(value = "to", required = false) String to,
        @RequestParam(value = "after", required = false) String after) {
        return service.find(objectType, objectId, action, actorUserId, from, to, after);
    }

    @GetMapping("/{recordId}")
    public AdminAuditRecordService.Detail read(@PathVariable("recordId") String recordId) { return service.read(recordId); }
}
