package cn.edu.club.system;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SystemController {
    private final DatabaseHealth database;

    public SystemController(DatabaseHealth database) { this.database = database; }

    @GetMapping("/api/system/health")
    public ResponseEntity<HealthResponse> health() {
        boolean ready = database.isAvailable();
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(new HealthResponse(ready ? "UP" : "DOWN"));
    }

    public record HealthResponse(String status) { }
}
