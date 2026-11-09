package cn.edu.club.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

class SecurityFoundationTest {
    private final CurrentUserProvider currentUsers = new CurrentUserProvider();
    private final AccessAuthorizer authorizer = new AccessAuthorizer(currentUsers);

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void databasePrincipalPreservesIdRoleStatusAndHidesPasswordFromCurrentUser() {
        authenticate(42, UserRole.CLUB_MANAGER);
        CurrentUser current = currentUsers.requireCurrentUser();
        assertEquals(42, current.userId());
        assertEquals("user-42", current.username());
        assertEquals(UserRole.CLUB_MANAGER, current.role());
        assertEquals(AccountStatus.ACTIVE, current.accountStatus());
    }

    @Test void rejectsAnonymousAndWrongPrincipalTypes() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertThrows(org.springframework.security.core.AuthenticationException.class,
                currentUsers::requireCurrentUser);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("forged", "", AuthorityUtils.NO_AUTHORITIES));
        assertThrows(org.springframework.security.core.AuthenticationException.class,
                currentUsers::requireCurrentUser);
    }

    @Test void singleAndMultipleRoleChecksUseAuthenticatedRole() {
        authenticate(1, UserRole.STUDENT);
        assertEquals(UserRole.STUDENT, authorizer.requireRole(UserRole.STUDENT).role());
        assertEquals(UserRole.STUDENT, authorizer.requireRole(UserRole.ADMIN, UserRole.STUDENT).role());
        assertThrows(AccessDeniedException.class, () -> authorizer.requireRole(UserRole.ADMIN));
    }

    @Test void sameUserConcealsOtherUsersAsNotFound() {
        authenticate(7, UserRole.STUDENT);
        assertEquals(7, authorizer.requireSameUser(7).userId());
        assertThrows(ResourceNotFoundException.class, () -> authorizer.requireSameUser(8));
    }

    @Test void sameClubAllowsOnlyAssignedMatchingClub() {
        authenticate(7, UserRole.CLUB_MANAGER);
        assertEquals(7, authorizer.requireSameClub(10, userId -> userId == 7 ? 10L : 99L).userId());
        assertThrows(ResourceNotFoundException.class, () -> authorizer.requireSameClub(10, userId -> 11L));
        assertThrows(ResourceNotFoundException.class, () -> authorizer.requireSameClub(10, userId -> null));
        assertThrows(ResourceNotFoundException.class, () -> authorizer.requireSameClub(10, userId -> -1L));
    }

    @Test void resourceHandlerReturnsConcealingNotFoundCode() {
        var response = new SecurityExceptionHandler().resourceNotFound();
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("RESOURCE_NOT_FOUND", response.getBody().code());
    }

    @Test void accessDeniedHandlerReturnsForbiddenCode() {
        var response = new SecurityExceptionHandler().accessDenied();
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("ACCESS_DENIED", response.getBody().code());
    }

    private void authenticate(long id, UserRole role) {
        AuthenticatedUser principal = new AuthenticatedUser(id, "user-" + id, "bcrypt", role, AccountStatus.ACTIVE);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, "", principal.getAuthorities()));
    }
}
