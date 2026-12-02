package cn.edu.club.event;

import cn.edu.club.club.ClubService;
import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.ResourceNotFoundException;
import cn.edu.club.security.UserRole;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public class PendingEventEditService {
    private final EventCreationRepository events;
    private final ClubService clubs;
    private final AccessAuthorizer access;
    private final BusinessTime time;
    public PendingEventEditService(EventCreationRepository events, ClubService clubs, AccessAuthorizer access, BusinessTime time) {
        this.events = events; this.clubs = clubs; this.access = access; this.time = time;
    }
    public EventCreationRepository.Event edit(long eventId, JsonNode body, String ifMatch) {
        var user = access.requireRole(UserRole.CLUB_MANAGER);
        var input = EventCreationInput.parse(body);
        // Existing resources always lock event -> stable user -> membership -> club.
        var current = events.lock(eventId).orElseThrow(ResourceNotFoundException::new);
        var membership = clubs.lockMembership(user.userId(), false);
        access.requireSameClub(current.clubId(), id -> id == user.userId() ? membership.clubId() : null);
        // Check enabled status only after ownership, so a foreign club's status is never exposed.
        clubs.requireActiveClub(current.clubId());
        if (!"PENDING_REVIEW".equals(current.lifecycle())) throw new PendingEventConflict("当前活动状态不允许编辑，请核实最新活动。");
        if (!editToken(current).equals(ifMatch)) throw new PendingEventConflict("活动已变更或缺少有效快照，请核实最新内容后重新编辑。");
        var now = time.now();
        if (!now.isBefore(input.deadline())) throw EventCreationInput.invalid("deadline", "报名截止时间须晚于服务器当前时间");
        if (input.registrationStartsAt() != null && !input.registrationStartsAt().isBefore(input.deadline()))
            throw EventCreationInput.invalid("registrationStartsAt", "报名开始时间须早于报名截止时间");
        if (!input.deadline().isBefore(input.startsAt())) throw EventCreationInput.invalid("startsAt", "活动开始时间须晚于报名截止时间");
        events.update(eventId, input);
        return events.find(eventId, current.clubId()).orElseThrow(ResourceNotFoundException::new);
    }
    /** Opaque content fingerprint, not an identity credential. Length-prefixed UTF-8 and nulls are unambiguous. */
    public static String editToken(EventCreationRepository.Event event) {
        try {
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            Object[] fields = {"event-edit-v2", event.eventId(), event.clubId(), event.title(), event.content(), event.location(),
                event.capacity(), event.deadline(), event.startsAt(), event.registrationStartsAt(), event.createdAt(), event.lifecycle(),
                event.registrationClosed(), event.publicCancellationReason()};
            for (Object field : fields) {
                if (field == null) { out.writeInt(-1); continue; }
                byte[] value = field.toString().getBytes(StandardCharsets.UTF_8);
                out.writeInt(value.length); out.write(value);
            }
            return "\"" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray())) + "\"";
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
