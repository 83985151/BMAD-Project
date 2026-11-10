package cn.edu.club.club;

/** Stable business errors for the future authenticated HTTP adapter. */
public final class ClubFailure extends RuntimeException {
    private final String code;
    private final int status;

    public ClubFailure(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public String code() { return code; }
    public int status() { return status; }

    static ClubFailure missing() { return new ClubFailure(404, "RESOURCE_NOT_FOUND", "资源不存在"); }
    static ClubFailure invalid(String message) { return new ClubFailure(400, "INVALID_CLUB_INPUT", message); }
    static ClubFailure disabled() { return new ClubFailure(409, "CLUB_DISABLED", "社团已停用"); }
}
