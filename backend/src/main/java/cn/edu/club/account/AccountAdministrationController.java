package cn.edu.club.account;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/admin/accounts")
public class AccountAdministrationController {
    private final AccountAdministrationService service;
    public AccountAdministrationController(AccountAdministrationService service) { this.service=service; }
    @GetMapping public List<AccountAdministrationService.AccountView> list() { return service.list(); }
    @PatchMapping("/{userId}/status") public ResponseEntity<AccountAdministrationService.AccountView> update(@PathVariable("userId") long userId, @Valid @RequestBody StatusRequest request) { return ResponseEntity.ok(service.changeStatus(userId, request.accountStatus())); }
    public record StatusRequest(@NotBlank String accountStatus) {}
}
