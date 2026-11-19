package cn.edu.club.event;

import java.util.Map;

public final class AdminGlobalEventQueryFailure extends RuntimeException {
    private final Map<String, String> fields;
    public AdminGlobalEventQueryFailure(Map<String, String> fields) {
        super("查询参数不正确"); this.fields = Map.copyOf(fields);
    }
    public Map<String, String> fields() { return fields; }
}
