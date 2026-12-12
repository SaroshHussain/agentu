package com.agentu.classroom;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
class ClassroomMaintenanceScheduler {

    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler classroomMaintenanceExecutor() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("classroom-maintenance-");
        return scheduler;
    }
}
