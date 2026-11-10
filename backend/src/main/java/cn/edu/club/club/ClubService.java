package cn.edu.club.club;

import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Internal business service. HTTP callers must use A's identity and role checks before calling. */
@Service
public class ClubService {
    private final ClubRepository repository;
    public ClubService(ClubRepository repository) { this.repository = repository; }

    public List<ClubRepository.Manager> managers() { return repository.managers(); }

    public List<ClubRepository.Club> list() { return repository.list(); }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClubRepository.Club create(String name, String description) {
        String normalized = name(name);
        String intro = description(description);
        try {
            return repository.find(repository.insert(normalized, intro), false).orElseThrow(ClubFailure::missing);
        } catch (DuplicateKeyException failure) { throw duplicateName(); }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClubRepository.Club update(long clubId, String name, String description) {
        String normalized = name(name);
        String intro = description(description);
        var current = repository.find(clubId, true).orElseThrow(ClubFailure::missing);
        if ("DISABLED".equals(current.status()) && !current.name().equals(normalized)) {
            throw new ClubFailure(409, "CLUB_NAME_RESERVED", "停用社团名称永久保留，不能改名释放");
        }
        try { repository.update(clubId, normalized, intro); }
        catch (DuplicateKeyException failure) { throw duplicateName(); }
        return repository.find(clubId, false).orElseThrow(ClubFailure::missing);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClubRepository.Club disable(long clubId) {
        repository.find(clubId, true).orElseThrow(ClubFailure::missing);
        repository.disable(clubId);
        return repository.find(clubId, false).orElseThrow(ClubFailure::missing);
    }

    /** Lock the stable user row first, including currently unassigned organizers. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void assign(long userId, Long clubId) {
        requireOrganizer(userId, true);
        if (clubId != null) repository.find(clubId, true).orElseThrow(ClubFailure::missing);
        repository.assign(userId, clubId);
    }

    /** Never cache this result in a session. */
    public Optional<ClubRepository.Membership> findMembership(long userId) {
        return repository.findMembership(userId);
    }

    /**
     * Called inside the owning business transaction, after any existing event lock.
     * New event creation has no existing event row and starts with these membership locks.
     * The caller applies A's same-club check to the returned clubId. User then club
     * locks serialize reassignment/disable until the business transaction commits.
     * No event or registration state is changed here.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ClubRepository.Membership lockMembership(long userId, boolean write) {
        requireOrganizer(userId, false);
        long clubId = repository.lockMembershipClubId(userId).orElseThrow(ClubFailure::missing);
        var club = repository.findShared(clubId).orElseThrow(ClubFailure::missing);
        if (write && !"ACTIVE".equals(club.status())) throw ClubFailure.disabled();
        return new ClubRepository.Membership(userId, club.clubId(), club.status());
    }

    /** New student business must hold this lock in its owning transaction; cancellation does not call it. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireActiveClub(long clubId) {
        var club = repository.findShared(clubId).orElseThrow(ClubFailure::missing);
        if (!"ACTIVE".equals(club.status())) throw ClubFailure.disabled();
    }

    private void requireOrganizer(long userId, boolean assignmentTarget) {
        String role = repository.lockRole(userId).orElseThrow(ClubFailure::missing);
        if (!"CLUB_MANAGER".equals(role)) {
            if (assignmentTarget) throw new ClubFailure(400, "INVALID_ORGANIZER_ROLE", "账号必须为社团负责人");
            throw new ClubFailure(403, "ACCESS_DENIED", "角色不足");
        }
    }

    private static String name(String name) {
        if (name == null) throw ClubFailure.invalid("社团名称必填");
        String value = name.replaceAll("(?U)^\\s+|\\s+$", "");
        int length = value.codePointCount(0, value.length());
        if (length < 1 || length > 100) throw ClubFailure.invalid("社团名称须为1至100字符");
        return value;
    }

    private static String description(String description) {
        String value = description == null ? "" : description;
        if (value.codePointCount(0, value.length()) > 1000) throw ClubFailure.invalid("社团简介最多1000字符");
        return value;
    }

    private static ClubFailure duplicateName() { return new ClubFailure(409, "CLUB_NAME_CONFLICT", "社团名称已存在"); }
}
