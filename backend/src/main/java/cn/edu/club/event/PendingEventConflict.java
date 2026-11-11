package cn.edu.club.event;

public final class PendingEventConflict extends RuntimeException {
    public PendingEventConflict(String message) { super(message); }
}
