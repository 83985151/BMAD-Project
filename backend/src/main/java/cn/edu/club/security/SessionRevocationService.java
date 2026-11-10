package cn.edu.club.security;

import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;

@Service
public class SessionRevocationService {
    private final SessionRegistry sessions;
    public SessionRevocationService(SessionRegistry sessions) { this.sessions = sessions; }
    public void register(String sessionId, AuthenticatedUser user) { sessions.registerNewSession(sessionId, user); }
    public void remove(String sessionId) { sessions.removeSessionInformation(sessionId); }
    public void revokeAll(long userId) {
        sessions.getAllPrincipals().stream().filter(AuthenticatedUser.class::isInstance).map(AuthenticatedUser.class::cast)
                .filter(user -> user.userId() == userId).forEach(user -> sessions.getAllSessions(user, false).forEach(SessionInformation::expireNow));
    }
    public boolean isExpired(String sessionId) {
        SessionInformation information = sessions.getSessionInformation(sessionId);
        return information != null && information.isExpired();
    }
}
