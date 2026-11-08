package cn.edu.club.time;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BusinessTimeConfiguration {
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock businessClock() { return Clock.systemUTC(); }
}
