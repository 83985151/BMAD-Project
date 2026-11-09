package cn.edu.club.event;

/**
 * 过渡状态值：不定义或推断尚未确认的完整生命周期枚举。
 * 最终枚举与表结构定稿后，由 B/C 协同替换；调用方不能据任意代码默认允许报名。
 */
public record EventLifecycle(String code) {
    public EventLifecycle {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("活动生命周期代码不能为空");
        }
    }
}
