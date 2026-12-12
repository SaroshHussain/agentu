package com.agentu.ai;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
class TaskStrategyFactory {

    private final Map<TaskType, TaskStrategy> strategies = new EnumMap<>(TaskType.class);

    TaskStrategyFactory(List<TaskStrategy> strategies) {
        for (TaskStrategy strategy : strategies) {
            if (this.strategies.putIfAbsent(strategy.type(), strategy) != null) {
                throw new IllegalStateException("Multiple AI strategies for " + strategy.type());
            }
        }
    }

    TaskStrategy forType(TaskType type) {
        TaskStrategy strategy = strategies.get(Objects.requireNonNull(type, "type"));
        if (strategy == null) {
            throw new IllegalArgumentException("No AI strategy for " + type);
        }
        return strategy;
    }
}
