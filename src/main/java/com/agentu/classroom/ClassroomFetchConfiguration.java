package com.agentu.classroom;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class ClassroomFetchConfiguration {

    @Bean(destroyMethod = "shutdown")
    ExecutorService classroomFetchExecutor() {
        return new ThreadPoolExecutor(4, 4, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(64),
                Thread.ofPlatform().name("agentu-classroom-fetch-", 0).factory());
    }
}
