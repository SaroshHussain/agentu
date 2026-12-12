package com.agentu.ai;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.TransientDataAccessResourceException;

import static org.assertj.core.api.Assertions.assertThat;

class AiTaskWorkerTest {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void retriesTheFinalWriteWithoutGeneratingAgain(boolean succeeds) {
        var store = new InterruptedTaskStore();
        var calls = new AtomicInteger();
        AIService ai = new AIService() {
            @Override
            public UUID submit(TaskType type, String input) {
                throw new UnsupportedOperationException();
            }

            @Override
            public UUID submit(UUID userId, TaskType type, String input) {
                throw new UnsupportedOperationException();
            }

            @Override
            public String run(TaskType type, String input) {
                calls.incrementAndGet();
                if (!succeeds) {
                    throw new IllegalStateException("provider failed");
                }
                return "generated notes";
            }
        };
        var worker = new AiTaskWorker(store, ai);

        worker.processNextTask();
        worker.processNextTask();

        assertThat(calls).hasValue(1);
        assertThat(store.writeAttempts).isEqualTo(2);
        assertThat(store.savedResult).isEqualTo(succeeds ? "generated notes" : null);
    }

    private static class InterruptedTaskStore extends AiTaskStore {

        private final Work task = new Work(UUID.randomUUID(), TaskType.NOTES, "lecture notes");
        private boolean claimed;
        private int writeAttempts;
        private String savedResult;

        InterruptedTaskStore() {
            super(null, null, ignored -> { });
        }

        @Override
        public Optional<Work> claimNext() {
            if (claimed) {
                return Optional.empty();
            }
            claimed = true;
            return Optional.of(task);
        }

        @Override
        public void complete(UUID id, String result) {
            recordWrite(id, result);
        }

        @Override
        public void recordFailure(UUID id) {
            recordWrite(id, null);
        }

        private void recordWrite(UUID id, String result) {
            assertThat(id).isEqualTo(task.id());
            if (++writeAttempts == 1) {
                throw new TransientDataAccessResourceException("interrupted write");
            }
            savedResult = result;
        }
    }
}
