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
                Draft a solution for the student to review. Use the supplied instructions and attachment text.
                Format the response with Draft answer and Step-by-step explanation headings.
                Flag missing information and assumptions. Remind the student to review the draft
                against their course rules before submitting any work.
                If the assignment cannot be solved reliably from the supplied information, do not invent an answer.
                Instead, provide a Manual completion guide with the missing inputs, actionable steps, and checks
                the student can perform to complete the work.

                Assignment instructions and attachments:
                """ + input;
    }
}
