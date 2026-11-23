package cn.edu.club.event;

import cn.edu.club.security.*;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminAuditRecordService {
    private static final Set<String> TYPES = Set.of("EVENT", "REGISTRATION");
    private static final Set<String> ACTIONS = Set.of("APPROVE", "REJECT", "CANCEL", "ADMIN_CANCEL");
    private static final DateTimeFormatter OUTPUT = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();
    private final AdminAuditRecordRepository repository;
    private final AccessAuthorizer access;

    public AdminAuditRecordService(AdminAuditRecordRepository repository, AccessAuthorizer access) {
        this.repository = repository; this.access = access;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Record(String recordId, String objectType, String objectId, String objectTitle, String clubId,
                         String clubName, String action, String actorUserId, String actorUsername,
                         String occurredAt, String reason, String eventId) {}
    public record Page(List<Record> records, String nextCursor) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(String recordId, String objectType, String objectId, String objectTitle, String clubId,
                         String clubName, String action, String actorUserId, String actorUsername,
                         String occurredAt, String reason, String opinion, String publicReason, String eventId, String abnormalType) {}

    @Transactional(readOnly = true)
    public Page find(String objectType, String objectIdText, String action, String actorText,
                     String fromText, String toText, String afterText) {
        access.requireRole(UserRole.ADMIN);
        LinkedHashMap<String, String> errors = new LinkedHashMap<>();
        if (objectType != null && !TYPES.contains(objectType)) errors.put("objectType", "对象类型无效");
        Long objectId = id(objectIdText, "objectId", errors);
        if (objectId != null && objectType == null) errors.put("objectType", "提供对象ID时必须指定对象类型");
        if (action != null && !ACTIONS.contains(action)) errors.put("action", "操作类型无效");
        Long actor = id(actorText, "actorUserId", errors);
        Instant from = instant(fromText, "from", errors), to = instant(toText, "to", errors);
        if (from != null && to != null && !from.isBefore(to)) errors.put("to", "结束时间必须晚于开始时间");
        AdminAuditRecordRepository.Cursor after = cursor(afterText, errors);
        if (!errors.isEmpty()) throw new AdminAuditRecordQueryFailure(errors);

        List<AdminAuditRecordRepository.Row> found = repository.find(objectType, objectId, action, actor, from, to, after);
        boolean more = found.size() > 50;
        List<AdminAuditRecordRepository.Row> pageRows = found.subList(0, Math.min(50, found.size()));
        List<Record> records = pageRows.stream().map(AdminAuditRecordService::record).toList();
        String next = more ? encode(pageRows.get(pageRows.size() - 1)) : null;
        return new Page(records, next);
    }

    @Transactional(readOnly = true)
    public Detail read(String recordId) {
        access.requireRole(UserRole.ADMIN);
        String[] parts = recordId.split(":", -1);
        if (parts.length != 2 || !(parts[0].equals("REVIEW") || parts[0].equals("CANCELLATION") || parts[0].equals("REGISTRATION"))) throw new ResourceNotFoundException();
        long id;
        try { if (!parts[1].matches("[1-9][0-9]*")) throw new NumberFormatException(); id = Long.parseLong(parts[1]); }
        catch (NumberFormatException failure) { throw new ResourceNotFoundException(); }
        var row = repository.findDetail(parts[0], id).orElseThrow(ResourceNotFoundException::new);
        Record common = record(row);
        return new Detail(common.recordId(), common.objectType(), common.objectId(), common.objectTitle(), common.clubId(),
            common.clubName(), common.action(), common.actorUserId(), common.actorUsername(), common.occurredAt(), common.reason(),
            row.sourceType().equals("REVIEW") ? row.reason() : null,
            row.sourceType().equals("CANCELLATION") ? row.reason() : null, row.sourceType().equals("REGISTRATION") ? Long.toString(row.eventId()) : null, row.sourceType().equals("REGISTRATION") ? repository.remediationAbnormalType(row.sourceRecordId()) : null);
    }

    private static Record record(AdminAuditRecordRepository.Row row) {
        return new Record(row.sourceType() + ":" + row.sourceRecordId(), row.sourceType().equals("REGISTRATION") ? "REGISTRATION" : "EVENT", Long.toString(row.objectId()),
            row.title(), Long.toString(row.clubId()), row.clubName(), row.action(), Long.toString(row.actorUserId()),
            row.actorUsername(), OUTPUT.format(row.occurredAt()), row.reason(), row.sourceType().equals("REGISTRATION") ? Long.toString(row.eventId()) : null);
    }
    private static Long id(String value, String field, Map<String, String> errors) {
        if (value == null) return null;
        try { if (!value.matches("[1-9][0-9]*")) throw new NumberFormatException(); return Long.parseLong(value); }
        catch (NumberFormatException failure) { errors.put(field, "须为规范正整数"); return null; }
    }
    private static Instant instant(String value, String field, Map<String, String> errors) {
        if (value == null) return null;
        try {
            OffsetDateTime parsed = OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            if (parsed.getNano() % 1_000_000 != 0) throw new DateTimeException("sub-millisecond precision");
            Instant result = parsed.toInstant();
            requireDatabaseRange(result);
            return result;
        }
        catch (DateTimeException failure) { errors.put(field, "须为带时区的ISO-8601时间"); return null; }
    }
    private static void requireDatabaseRange(Instant value) {
        int year = LocalDateTime.ofInstant(value, ZoneOffset.UTC).getYear();
        if (year < 1000 || year > 9999) throw new DateTimeException("outside MySQL DATETIME range");
    }
    private static String encode(AdminAuditRecordRepository.Row row) {
        String raw = "v2:" + row.occurredAt().toEpochMilli() + ":" + row.sourceRank() + ":" + row.sourceRecordId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.US_ASCII));
    }
    private static AdminAuditRecordRepository.Cursor cursor(String value, Map<String, String> errors) {
        if (value == null) return null;
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(value);
            if (!Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(value)) throw new IllegalArgumentException();
            String[] parts = new String(decoded, StandardCharsets.US_ASCII).split(":", -1);
            if (parts.length != 4 || !parts[0].equals("v2") || !parts[1].matches("-?[0-9]+") || !parts[2].matches("[012]") || !parts[3].matches("[1-9][0-9]*")) throw new IllegalArgumentException();
            Instant occurredAt = Instant.ofEpochMilli(Long.parseLong(parts[1]));
            requireDatabaseRange(occurredAt);
            return new AdminAuditRecordRepository.Cursor(occurredAt, Integer.parseInt(parts[2]), Long.parseLong(parts[3]));
        } catch (RuntimeException failure) { errors.put("after", "游标版本不支持或游标无效，请刷新首屏"); return null; }
    }
}
