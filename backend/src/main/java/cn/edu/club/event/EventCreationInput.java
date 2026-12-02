package cn.edu.club.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.DateTimeException;
import java.util.Set;
import cn.edu.club.time.BusinessTime;

public record EventCreationInput(String title, String content, String location, int capacity,
                                 Instant deadline, Instant startsAt, Instant registrationStartsAt) {
    private static final Set<String> FIELDS = Set.of("title", "content", "location", "capacity", "deadline", "startsAt", "registrationStartsAt");
    public EventCreationInput(String title, String content, String location, int capacity, Instant deadline, Instant startsAt) {
        this(title, content, location, capacity, deadline, startsAt, null);
    }

    public static EventCreationInput parse(JsonNode body) {
        if (body == null || !body.isObject()) throw invalid("request", "请求须为活动信息对象");
        body.fieldNames().forEachRemaining(name -> {
            if (!FIELDS.contains(name)) throw invalid("request", "不允许提交身份、社团、状态或其他额外字段");
        });
        String title = text(body, "title", 100, true);
        String content = text(body, "content", 5000, false);
        String location = text(body, "location", 200, true);
        JsonNode capacity = body.get("capacity");
        if (capacity == null || !capacity.isIntegralNumber() || !capacity.canConvertToInt() || capacity.intValue() <= 0)
            throw invalid("capacity", "容量须为正整数，最大2147483647");
        return new EventCreationInput(title, content, location, capacity.intValue(), time(body, "deadline"), time(body, "startsAt"),
            body.has("registrationStartsAt") ? time(body, "registrationStartsAt") : null);
    }

    private static String text(JsonNode body, String field, int maximum, boolean trim) {
        JsonNode node = body.get(field);
        if (node == null || !node.isTextual()) throw invalid(field, "此字段必填且须为纯文本");
        String raw = node.textValue();
        String stripped = raw.replaceAll("(?U)^\\s+|\\s+$", "");
        String value = trim ? stripped : raw;
        if (stripped.isEmpty() || value.codePointCount(0, value.length()) > maximum)
            throw invalid(field, "此字段须为1至" + maximum + "个Unicode字符，不能仅含空白");
        // Reject invalid UTF-16 rather than silently storing replacement characters.
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) throw invalid(field, "文本包含无效字符");
            } else if (Character.isLowSurrogate(c)) throw invalid(field, "文本包含无效字符");
        }
        return value;
    }

    private static Instant time(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isTextual()) throw invalid(field, "时间须为带时区偏移的ISO-8601格式");
        try {
            Instant value = BusinessTime.normalize(OffsetDateTime.parse(node.textValue()).toInstant());
            int year = value.atOffset(ZoneOffset.UTC).getYear();
            if (year < 1000 || year > 9999) throw invalid(field, "时间超出数据库支持范围");
            return value;
        } catch (DateTimeException | ArithmeticException failure) {
            throw invalid(field, "时间须为有效的带时区偏移ISO-8601格式");
        }
    }
    static EventInputFailure invalid(String field, String message) { return new EventInputFailure(field, message); }
}
