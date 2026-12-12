package com.agentu.ai;

import org.springframework.stereotype.Component;

@Component
class NotesStrategy implements TaskStrategy {

    @Override
    public TaskType type() {
        return TaskType.NOTES;
    }

    @Override
    public String prompt(String input) {
        return """
                Write study notes grounded in the lecture material below. Include an overview, key concepts,
                definitions, practical explanations, and a summary.

                Lecture material:
                """ + input;
    }
}
