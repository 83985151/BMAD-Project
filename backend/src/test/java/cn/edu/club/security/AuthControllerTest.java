package cn.edu.club.security;

import cn.edu.club.account.AccountRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import java.util.Optional;
import jakarta.servlet.ServletException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.session.SessionRegistry;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class,
        SecurityExceptionHandler.class, SessionRevocationService.class, ExpiredSessionFilter.class})
class AuthControllerTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @MockitoBean AccountRepository accounts;
    @Autowired SessionRegistry sessionRegistry;
    @Autowired SessionRevocationService sessions;

    @BeforeEach
    void activeAfterAuthenticationByDefault() {
        lenient().when(accounts.isActive(anyLong())).thenReturn(true);
    }

    @Test
    void loginCreatesSessionAndReturnsDatabaseRole() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("dev_student"))
                .andExpect(jsonPath("$.userId").value("1"))
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.password").doesNotExist());
}
    @Test
    void wrongPasswordAndDisabledAccountAreRejected() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        when(accounts.findByUsername("disabled")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(2, "disabled", new BCryptPasswordEncoder().encode("correct-password"), "ADMIN", "DISABLED")));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"disabled\",\"password\":\"correct-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void allDatabaseRolesAreReturnedAndClientCannotChooseAnotherRole() throws Exception {
        String hash = new BCryptPasswordEncoder().encode("correct-password");
        for (String[] account : new String[][]{{"dev_student", "STUDENT", "11"},
                {"dev_manager", "CLUB_MANAGER", "22"}, {"dev_admin", "ADMIN", "33"}}) {
            when(accounts.findByUsername(account[0])).thenReturn(Optional.of(
                    new AccountRepository.AccountRecord(Long.parseLong(account[2]), account[0], hash, account[1], "ACTIVE")));
            mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                            .content("{\"username\":\"" + account[0] + "\",\"password\":\"correct-password\",\"role\":\"ADMIN\",\"userId\":\"999\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(account[2]))
                    .andExpect(jsonPath("$.role").value(account[1]));
        }
    }

    @Test
    void unknownAndInvalidRequestsAreRejected() throws Exception {
        when(accounts.findByUsername("missing")).thenReturn(Optional.empty());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"missing\",\"password\":\"correct-password\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginRequiresCsrfAndSessionCanBeReusedUntilLogout() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isForbidden());
        var login = mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("1"))
                .andExpect(jsonPath("$.username").value("dev_student"))
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.password").doesNotExist());
        mvc.perform(post("/api/auth/logout").with(csrf()).session(session)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void loginRotatesSessionIdAndRejectsStaleCsrfToken() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        MockHttpSession session = new MockHttpSession();
        String originalId = session.getId();
        var preLoginCsrfResponse = mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn();
        String preLoginToken = objectMapper.readTree(preLoginCsrfResponse.getResponse().getContentAsString())
                .get("token").asText();
        mvc.perform(post("/api/auth/login").session(session)
                        .header("X-CSRF-TOKEN", preLoginToken).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertNotEquals(originalId, session.getId());
        mvc.perform(post("/api/auth/logout").session(session).header("X-CSRF-TOKEN", preLoginToken))
                .andExpect(status().isForbidden());
        var authenticatedCsrfResponse = mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn();
        String authenticatedToken = objectMapper.readTree(authenticatedCsrfResponse.getResponse().getContentAsString())
                .get("token").asText();
        org.junit.jupiter.api.Assertions.assertNotEquals(preLoginToken, authenticatedToken);
        mvc.perform(post("/api/auth/logout").session(session).header("X-CSRF-TOKEN", authenticatedToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void consecutiveLoginInSameBrowserRemovesPreviousRegistryId() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/api/auth/login").with(csrf()).session(session).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk());
        String firstAuthenticatedId = session.getId();
        assertNotNull(sessionRegistry.getSessionInformation(firstAuthenticatedId));

        mvc.perform(post("/api/auth/login").with(csrf()).session(session).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk());

        assertNotEquals(firstAuthenticatedId, session.getId());
        assertNull(sessionRegistry.getSessionInformation(firstAuthenticatedId));
        assertNotNull(sessionRegistry.getSessionInformation(session.getId()));
        long registeredSessions = sessionRegistry.getAllPrincipals().stream()
                .flatMap(principal -> sessionRegistry.getAllSessions(principal, true).stream())
                .filter(info -> !info.isExpired()).count();
        assertEquals(1, registeredSessions);
    }

    @Test
    void postAuthenticationDatabaseFailureInvalidatesNewSessionAndRegistryEntry() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        when(accounts.isActive(1)).thenThrow(new DataAccessResourceFailureException("database unavailable"));
        MockHttpSession session = new MockHttpSession();

        assertThrows(ServletException.class, () -> mvc.perform(post("/api/auth/login").with(csrf()).session(session)
                .contentType("application/json")
                .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}")));

        assertTrue(session.isInvalid());
        assertNull(sessionRegistry.getSessionInformation(session.getId()));
    }

    @Test
    void disabledDuringPostAuthenticationRecheckRejectsLoginAndCleansSession() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        when(accounts.isActive(1)).thenReturn(false);
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/api/auth/login").with(csrf()).session(session).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        assertTrue(session.isInvalid());
        assertNull(sessionRegistry.getSessionInformation(session.getId()));
    }

    @Test
    void revocationRejectsOldGetAndOldCsrfPostAndReenableDoesNotRestoreSessions() throws Exception {
        when(accounts.findByUsername("dev_student")).thenReturn(Optional.of(
                new AccountRepository.AccountRecord(1, "dev_student", new BCryptPasswordEncoder().encode("correct-password"), "STUDENT", "ACTIVE")));
        MockHttpSession getSession = loginSession();
        MockHttpSession postSession = loginSession();
        String oldToken = objectMapper.readTree(mvc.perform(get("/api/auth/csrf").session(postSession))
                .andReturn().getResponse().getContentAsString()).get("token").asText();

        sessions.revokeAll(1);
        when(accounts.isActive(1)).thenReturn(true);

        mvc.perform(get("/api/auth/me").session(getSession)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
        mvc.perform(post("/api/auth/logout").session(postSession).header("X-CSRF-TOKEN", oldToken))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
    }

    private MockHttpSession loginSession() throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json")
                        .content("{\"username\":\"dev_student\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }
}
