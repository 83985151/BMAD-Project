package cn.edu.club.event;

import java.util.Map;

public final class EventInputFailure extends RuntimeException {
    private final Map<String, String> fields;
    public EventInputFailure(String field, String message) {
        super(message); fields = Map.of(field, message);
    }
    public Map<String, String> fields() { return fields; }
}
