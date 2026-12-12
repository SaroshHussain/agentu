package com.agentu.ai;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
class AiTaskScheduler {

    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler aiWorkerScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-worker-");
        return scheduler;
    }
}
