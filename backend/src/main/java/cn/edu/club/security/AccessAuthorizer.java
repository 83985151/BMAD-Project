package cn.edu.club.security;

import java.util.Arrays;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
public class AccessAuthorizer {
    private final CurrentUserProvider currentUsers;

    public AccessAuthorizer(CurrentUserProvider currentUsers) { this.currentUsers = currentUsers; }

    public CurrentUser requireRole(UserRole... allowed) {
        CurrentUser current = currentUsers.requireCurrentUser();
        if (allowed == null || Arrays.stream(allowed).noneMatch(current.role()::equals)) {
            throw new AccessDeniedException("Role is not allowed");
        }
        return current;
    }

    public CurrentUser requireSameUser(long ownerUserId) {
        CurrentUser current = currentUsers.requireCurrentUser();
        if (current.userId() != ownerUserId) throw new ResourceNotFoundException();
        return current;
    }

    public CurrentUser requireSameClub(long resourceClubId, ClubMembershipResolver memberships) {
        CurrentUser current = currentUsers.requireCurrentUser();
        if (memberships == null) throw new ResourceNotFoundException();
        Long currentClubId = memberships.findClubIdByUserId(current.userId());
        if (currentClubId == null || resourceClubId <= 0 || currentClubId <= 0
                || resourceClubId != currentClubId) throw new ResourceNotFoundException();
        return current;
    }
}
