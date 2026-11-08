package cn.edu.club.event;

/** 报名协作入口；调用者负责鉴权及开启非只读 READ_COMMITTED 事务。 */
public interface EventRegistrationAccess {
    LockedEvent lockForRegistration(Long eventId);
}
