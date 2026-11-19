package cn.edu.club.event;

import java.util.Map;

public class AdminAuditRecordQueryFailure extends RuntimeException {
    private final Map<String, String> fields;

    public AdminAuditRecordQueryFailure(Map<String, String> fields) {
        super("审计记录查询参数无效");
        this.fields = Map.copyOf(fields);
    }

    public Map<String, String> fields() { return fields; }
}
