package cn.edu.club.event;

import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.ResourceNotFoundException;
import cn.edu.club.security.UserRole;
import java.time.Instant;
import java.time.format.DateTimeFormatterBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminGlobalEventService {
    private final AdminGlobalEventRepository repository;
    private final AccessAuthorizer access;

    public AdminGlobalEventService(AdminGlobalEventRepository repository, AccessAuthorizer access) {
        this.repository = repository; this.access = access;
    }

    public record Summary(String eventId, String clubId, String clubName, String clubStatus, String title,
                          String startsAt, String deadline, String location, int capacity, String createdAt,
                          String lifecycle, boolean registrationClosed) {}
    public record Detail(String eventId, String clubId, String clubName, String clubStatus, String title,
                         String startsAt, String deadline, String location, int capacity, String createdAt,
                         String lifecycle, boolean registrationClosed, String content, String publicCancellationReason) {}

    @Transactional(readOnly = true)
    public List<Summary> find(String keyword, String clubIdText, String lifecycle, String closedText, String afterIdText) {
        access.requireRole(UserRole.ADMIN);
        var errors = new LinkedHashMap<String, String>();
        String normalized = keyword == null ? null : trimUnicodeSpace(keyword);
        if (normalized != null && normalized.codePointCount(0, normalized.length()) > 100)
            errors.put("keyword", "关键词最多100个Unicode字符");
        Long clubId = positiveId(clubIdText, "clubId", errors);
        long afterId = cursor(afterIdText, errors);
        Boolean closed = bool(closedText, errors);
        if (lifecycle != null && lifecycle.isEmpty()) errors.put("lifecycle", "生命周期代码不能为空");
        else if (lifecycle != null && !lifecycle.equals(trimUnicodeSpace(lifecycle)))
            errors.put("lifecycle", "生命周期代码不能包含首尾空白");
        if (!errors.isEmpty()) throw new AdminGlobalEventQueryFailure(errors);
        String pattern = normalized == null || normalized.isEmpty() ? null : "%" + escape(normalized) + "%";
        return repository.find(pattern, clubId, lifecycle, closed, afterId).stream().map(AdminGlobalEventService::summary).toList();
    }

    @Transactional(readOnly = true)
    public Detail read(String eventIdText) {
        access.requireRole(UserRole.ADMIN);
        long eventId;
        try {
            if (!eventIdText.matches("[1-9][0-9]*")) throw new NumberFormatException();
            eventId = Long.parseLong(eventIdText);
        } catch (NumberFormatException failure) { throw new ResourceNotFoundException(); }
        var row = repository.findDetail(eventId).orElseThrow(ResourceNotFoundException::new);
        return new Detail(Long.toString(row.eventId()), Long.toString(row.clubId()), row.clubName(), row.clubStatus(),
            row.title(), format(row.startsAt()), format(row.deadline()), row.location(), row.capacity(), format(row.createdAt()),
            row.lifecycle(), row.registrationClosed(), row.content(), row.publicCancellationReason());
    }

    private static Summary summary(AdminGlobalEventRepository.Row row) {
        return new Summary(Long.toString(row.eventId()), Long.toString(row.clubId()), row.clubName(), row.clubStatus(),
            row.title(), format(row.startsAt()), format(row.deadline()), row.location(), row.capacity(), format(row.createdAt()),
            row.lifecycle(), row.registrationClosed());
    }
    private static Long positiveId(String text, String field, LinkedHashMap<String, String> errors) {
        if (text == null) return null;
        try { if (!text.matches("[1-9][0-9]*")) throw new NumberFormatException(); return Long.parseLong(text); }
        catch (NumberFormatException e) { errors.put(field, "社团ID须为规范正整数"); return null; }
    }
    private static long cursor(String text, LinkedHashMap<String, String> errors) {
        if (text == null) return 0;
        try { if (!text.matches("0|[1-9][0-9]*")) throw new NumberFormatException(); return Long.parseLong(text); }
        catch (NumberFormatException e) { errors.put("afterId", "游标须为规范非负整数"); return 0; }
    }
    private static Boolean bool(String text, LinkedHashMap<String, String> errors) {
        if (text == null) return null;
        if ("true".equals(text)) return true;
        if ("false".equals(text)) return false;
        errors.put("registrationClosed", "报名关闭状态只接受true或false"); return null;
    }
    private static String escape(String value) { return value.replace("!", "!!").replace("%", "!%").replace("_", "!_"); }
    private static String trimUnicodeSpace(String value) {
        int start = 0, end = value.length();
        while (start < end) { int cp = value.codePointAt(start); if (!space(cp)) break; start += Character.charCount(cp); }
        while (start < end) { int cp = value.codePointBefore(end); if (!space(cp)) break; end -= Character.charCount(cp); }
        return value.substring(start, end);
    }
    private static boolean space(int codePoint) { return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint); }
    private static String format(Instant value) { return value == null ? null : new DateTimeFormatterBuilder().appendInstant(3).toFormatter().format(value); }
}
