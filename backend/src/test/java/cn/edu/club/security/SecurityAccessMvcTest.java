package cn.edu.club.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(SecurityAccessTestController.class)
@Import({SecurityConfig.class, CurrentUserProvider.class, AccessAuthorizer.class, SecurityExceptionHandler.class})
class SecurityAccessMvcTest {
    @Autowired MockMvc mvc;

    @Test void roleDenialIsJson403() throws Exception {
        mvc.perform(get("/test/access/admin").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(tokenFor(7, UserRole.STUDENT))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test void ownershipDenialIsConcealingJson404() throws Exception {
        mvc.perform(get("/test/access/users/8").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(tokenFor(7, UserRole.STUDENT))))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test void forgedCurrentClubParameterCannotBypassServerResolver() throws Exception {
        mvc.perform(get("/test/access/clubs/11?currentClubId=11")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(tokenFor(7, UserRole.CLUB_MANAGER))))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test void allowedRoleOwnerAndClubRequestsSucceed() throws Exception {
        mvc.perform(get("/test/access/admin").with(authentication(tokenFor(1, UserRole.ADMIN))))
                .andExpect(status().isOk());
        mvc.perform(get("/test/access/users/7").with(authentication(tokenFor(7, UserRole.STUDENT))))
                .andExpect(status().isOk());
        mvc.perform(get("/test/access/clubs/10").with(authentication(tokenFor(7, UserRole.CLUB_MANAGER))))
                .andExpect(status().isOk());
    }

    @Test void forgedSessionCookieAndIdentityParametersRemainAnonymous() throws Exception {
        mvc.perform(get("/test/access/admin?role=ADMIN&userId=1")
                        .cookie(new jakarta.servlet.http.Cookie("JSESSIONID", "forged-session")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor authentication(
            UsernamePasswordAuthenticationToken token) {
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(token);
    }

    private UsernamePasswordAuthenticationToken tokenFor(long id, UserRole role) {
        AuthenticatedUser principal = new AuthenticatedUser(id, "user-" + id, "bcrypt", role, AccountStatus.ACTIVE);
        return UsernamePasswordAuthenticationToken.authenticated(principal, "", principal.getAuthorities());
    }

}

@RestController
@RequestMapping("/test/access")
class SecurityAccessTestController {
    private final AccessAuthorizer access;
    SecurityAccessTestController(AccessAuthorizer access) { this.access = access; }

    @GetMapping("/admin") void admin() { access.requireRole(UserRole.ADMIN); }
    @GetMapping("/users/{ownerUserId}") void user(@PathVariable("ownerUserId") long ownerUserId) {
        access.requireSameUser(ownerUserId);
    }
    @GetMapping("/clubs/{resourceClubId}") void club(@PathVariable("resourceClubId") long resourceClubId) {
        access.requireSameClub(resourceClubId, userId -> userId == 7 ? 10L : null);
    }
}
