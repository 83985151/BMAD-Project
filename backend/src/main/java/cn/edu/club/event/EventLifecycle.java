package cn.edu.club.event;

/**
 * 报名接入使用的最小生命周期代码；其余完整生命周期仍待Q-06补齐。
 * 保留原始未知代码供诊断，不通过规范化将非法代码变为已发布。
 */
public record EventLifecycle(String code) {
    public static final String PENDING_REVIEW = "PENDING_REVIEW";
    public static final String REJECTED = "REJECTED";
    public static final String PUBLISHED = "PUBLISHED";
    public static final String CANCELLED = "CANCELLED";

    public EventLifecycle {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("活动生命周期代码不能为空");
        }
    }

    /**
     * 在构造C的报名事实前调用。false仅表示已发布且未取消，绝非允许新增。
     * 调用方仍须鉴权、持活动锁并检查关闭、截止、社团状态及请求前置条件；
     * 合法同轮重试和新增/重报须分开处理，不能因关闭/截止提前拒绝只读结果。
     * 取消态交由既有U3/BR-06处理；本方法不执行失效写入。
     */
    public boolean cancelledForRegistration() {
        return switch (code) {
            case PUBLISHED -> false;
            case CANCELLED -> true;
            default -> throw new EventRegistrationStateException(code);
        };
    }
}
