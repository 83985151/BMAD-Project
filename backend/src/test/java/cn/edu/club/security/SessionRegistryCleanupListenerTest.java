package cn.edu.club.security;

import jakarta.servlet.http.HttpSessionEvent;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.session.SessionRegistryImpl;

import static org.junit.jupiter.api.Assertions.assertNull;

class SessionRegistryCleanupListenerTest {
    @Test
    void destroyedOrTimedOutSessionIsRemovedFromRegistry() {
        SessionRegistryImpl registry = new SessionRegistryImpl();
        SessionRevocationService sessions = new SessionRevocationService(registry);
        MockHttpSession session = new MockHttpSession(null, "expired-session");
        sessions.register(session.getId(), new AuthenticatedUser(1, "student", "secret", UserRole.STUDENT, AccountStatus.ACTIVE));

        new SessionRegistryCleanupListener(sessions).sessionDestroyed(new HttpSessionEvent(session));

        assertNull(registry.getSessionInformation(session.getId()));
    }
}
