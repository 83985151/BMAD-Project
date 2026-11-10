package cn.edu.club.club;

import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class ClubAdminController {
    private final ClubService clubs;
    private final AccessAuthorizer access;
    public ClubAdminController(ClubService clubs, AccessAuthorizer access) { this.clubs = clubs; this.access = access; }
    public record ClubInput(String name, String description) {}
    public record MembershipInput(JsonNode clubId) {}
    public record ClubView(String clubId, String name, String description, String status) {
        static ClubView from(ClubRepository.Club club) { return new ClubView(Long.toString(club.clubId()), club.name(), club.description(), club.status()); }
    }
    public record ManagerView(String userId, String username, String accountStatus, String clubId) {}
    @GetMapping("/clubs")
    public List<ClubView> list() { access.requireRole(UserRole.ADMIN); return clubs.list().stream().map(ClubView::from).toList(); }
    @PostMapping("/clubs") @ResponseStatus(HttpStatus.CREATED)
    public ClubView create(@RequestBody ClubInput input) { access.requireRole(UserRole.ADMIN); return ClubView.from(clubs.create(input.name(), input.description())); }
    @PutMapping("/clubs/{clubId}")
    public ClubView update(@PathVariable("clubId") String clubId, @RequestBody ClubInput input) { access.requireRole(UserRole.ADMIN); return ClubView.from(clubs.update(id(clubId), input.name(), input.description())); }
    @PostMapping("/clubs/{clubId}/disable")
    public ClubView disable(@PathVariable("clubId") String clubId) { access.requireRole(UserRole.ADMIN); return ClubView.from(clubs.disable(id(clubId))); }
    @GetMapping("/club-managers")
    public List<ManagerView> managers() {
        access.requireRole(UserRole.ADMIN);
        return clubs.managers().stream().map(m -> new ManagerView(Long.toString(m.userId()), m.username(), m.accountStatus(), m.clubId() == null ? null : Long.toString(m.clubId()))).toList();
    }
    @PutMapping("/club-managers/{userId}/membership") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(@PathVariable("userId") String userId, @RequestBody MembershipInput input) {
        access.requireRole(UserRole.ADMIN);
        JsonNode value = input.clubId();
        if (value == null) throw ClubFailure.invalid("clubId必填，解除归属请传null");
        if (!value.isNull() && !value.isTextual()) throw ClubFailure.invalid("clubId须为字符串或null");
        clubs.assign(id(userId), value.isNull() ? null : id(value.textValue()));
    }
    private static long id(String value) {
        try { if (value == null || !value.matches("[1-9][0-9]*")) throw new NumberFormatException(); return Long.parseLong(value); }
        catch (NumberFormatException failure) { throw ClubFailure.invalid("ID须为有效的正整数字符串"); }
    }
}
