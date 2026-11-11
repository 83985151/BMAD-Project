package cn.edu.club.event;

import java.util.Map;

public class StudentEventQueryFailure extends RuntimeException {
    private final Map<String,String> fields;
    public StudentEventQueryFailure(Map<String,String> fields) {
        super("活动查询参数无效");
        this.fields = Map.copyOf(fields);
    }
    public Map<String,String> fields() { return fields; }
}
