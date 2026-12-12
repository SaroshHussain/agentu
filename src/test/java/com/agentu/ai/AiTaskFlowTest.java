package com.agentu.ai;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.agentu.AgentUApplication;
import com.agentu.common.persistence.AiTask;
import com.agentu.common.persistence.TaskStatus;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;

class AiTaskFlowTest {

    private static final AtomicInteger FAILURES = new AtomicInteger();
    private static ConfigurableApplicationContext context;

    @BeforeAll
    static void startBackend() {
        context = new SpringApplicationBuilder(AgentUApplication.class, TestAdapterConfiguration.class).run(
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:ai-tasks",
                "--spring.jpa.hibernate.ddl-auto=create-drop");
    }

    @AfterAll
    static void stopBackend() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void retriesAProviderFailureBeforeMarkingTheTaskFailed() throws InterruptedException {
        UUID taskId = context.getBean(AIService.class).submit(TaskType.SOLVE, "An assignment");

        AiTask task = awaitTerminalTask(taskId);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(task.getAttempts()).isEqualTo(3);
        assertThat(FAILURES.get()).isEqualTo(3);
        assertThat(task.getError()).isNotBlank().doesNotContain("internal provider detail");
        assertThat(task.getResult()).isNull();
    }

    private static AiTask awaitTerminalTask(UUID taskId) throws InterruptedException {
        var factory = context.getBean(EntityManagerFactory.class);
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            AiTask task = factory.callInTransaction(entityManager -> entityManager.find(AiTask.class, taskId));
            if (task != null && (task.getStatus() == TaskStatus.DONE || task.getStatus() == TaskStatus.FAILED)) {
                return task;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Task did not reach a terminal state: " + taskId);
    }

    static class TestAdapterConfiguration {

        @Bean
        @Primary
        LLMAdapter testAdapter() {
            return (type, prompt) -> {
                if (type == TaskType.SOLVE) {
                    FAILURES.incrementAndGet();
                    throw new IllegalStateException("internal provider detail");
                }
                return "Test response";
            };
        }
    }
}
