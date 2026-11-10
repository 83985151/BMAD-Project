package cn.edu.club.event;

/** 内部状态门禁失败，不是HTTP错误契约；调用方须停止相关报名处理。 */
public final class EventRegistrationStateException extends IllegalStateException {
    private final String lifecycleCode;

    public EventRegistrationStateException(String lifecycleCode) {
        super("当前活动生命周期不支持报名处理");
        this.lifecycleCode = lifecycleCode;
    }

    /** 仅用于服务端分类/诊断，不直接当作用户可见错误内容。 */
    public String lifecycleCode() { return lifecycleCode; }
}
