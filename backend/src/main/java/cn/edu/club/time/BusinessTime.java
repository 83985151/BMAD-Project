package cn.edu.club.time;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** 名额动作应先取得活动锁，再调用 now()；测试可注入固定 Clock。 */
@Component
public class BusinessTime {
    private final Clock clock;

    public BusinessTime(Clock clock) { this.clock = clock; }

    public Instant now() { return normalize(clock.instant()); }

    public static Instant normalize(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MILLIS);
    }
}
