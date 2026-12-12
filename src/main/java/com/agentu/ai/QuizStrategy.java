package com.agentu.ai;

import org.springframework.stereotype.Component;

@Component
class QuizStrategy implements TaskStrategy {

    static final String NOTES_HEADING = "Notes:\n";

    @Override
    public TaskType type() {
        return TaskType.QUIZ;
    }

    @Override
    public String prompt(String input) {
        return """
                Write 1 to 5 multiple-choice questions grounded in the notes below. Return a JSON object
                with a questions array. Each question contains a prompt, an array of 2 to 6 distinct options,
                a zero-based correctOptionIndex, and a short explanation. Use plain text for every string.

                """ + NOTES_HEADING + input;
    }
}
