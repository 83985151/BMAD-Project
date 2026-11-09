package cn.edu.club.event;

/** 内部异常，HTTP 映射留待业务入口契约确定。 */
public class EventNotFoundException extends RuntimeException {
    public EventNotFoundException(Long eventId) {
        super("活动不存在：" + eventId);
    }
}
