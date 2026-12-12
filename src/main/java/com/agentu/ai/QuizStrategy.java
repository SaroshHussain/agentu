package com.agentu.ai;

import org.springframework.stereotype.Component;

@Component
class QuizStrategy implements TaskStrategy {

    @Override
    public TaskType type() {
        return TaskType.QUIZ;
    }

    @Override
    public String prompt(String input) {
        return """
                Write multiple-choice questions based on the notes below. For each question, provide
                plausible options, one correct answer, and a short explanation.

                Notes:
                """ + input;
    }
}
