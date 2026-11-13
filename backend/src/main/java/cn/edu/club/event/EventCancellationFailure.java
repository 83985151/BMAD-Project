package cn.edu.club.event;
public class EventCancellationFailure extends RuntimeException {
    private final String code;
    public EventCancellationFailure(String code, String message) { super(message); this.code=code; }
    public String code() { return code; }
}
