package cn.edu.club.registration.application;

/** 公开本人结果快照；所有BIGINT标识/版本均为字符串，不含学生身份和持久排序键。 */
public record RegistrationView(String registrationId, String eventId, String round, String version,
        String participationState, String registeredAt, Long waitlistPosition, String publicCancellationReason) {}
