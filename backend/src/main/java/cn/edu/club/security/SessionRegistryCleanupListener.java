package cn.edu.club.security;

import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;

final class SessionRegistryCleanupListener implements HttpSessionListener {
    private final SessionRevocationService sessions;

    SessionRegistryCleanupListener(SessionRevocationService sessions) {
        this.sessions = sessions;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        sessions.remove(event.getSession().getId());
    }
}
