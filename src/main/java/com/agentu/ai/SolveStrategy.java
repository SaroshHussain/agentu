package com.agentu.ai;

import org.springframework.stereotype.Component;

@Component
class SolveStrategy implements TaskStrategy {

    @Override
    public TaskType type() {
        return TaskType.SOLVE;
    }

    @Override
    public String prompt(String input) {
        return """
                Draft a solution for the student to review. Explain the reasoning step by step and
                flag any assumption you make about missing requirements.

                Assignment instructions and attachments:
                """ + input;
    }
}
