package com.agentu.ai;

import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
class MockLLMAdapter implements LLMAdapter {

    private final MockQuizAnswer quizzes;

    MockLLMAdapter(MockQuizAnswer quizzes) {
        this.quizzes = quizzes;
    }

    @Override
    public String generate(TaskType type, String prompt) {
        Objects.requireNonNull(prompt, "prompt");
        return switch (type) {
            case NOTES -> "Sample notes about cohesion and coupling.";
            case QUIZ -> quizzes.forPrompt(prompt);
            case SOLVE -> mockDraft(prompt);
            case JOB_EXTRACT -> "Sample job: Java Intern at Example Labs.";
        };
    }

    @Override
    public String generateAssignmentSolution(String prompt) {
        throw new IllegalStateException("Groq is required for assignment solutions");
    }

    private String mockDraft(String prompt) {
        int start = prompt.indexOf("Assignment:");
        String assignment = start < 0 ? prompt : prompt.substring(start);
        if (assignment.startsWith("Assignment: Design Patterns Exercise\n")) {
            return """
                    ## Draft answer
                    Use the Observer pattern to notify students when an assignment changes. The Classroom service
                    publishes an assignment event, and the notification service observes it.

                    ## Step-by-step explanation
                    1. Represent the new assignment with an event containing the owner and assignment IDs.
                    2. Publish the event after the assignment is saved.
                    3. Have the notification listener subscribe to the event and create the reminder independently.
                    4. In the class diagram, show the publisher, the event, and the subscribing listener.

                    Review this example against your course requirements before submitting any work.
                    """;
        }
        return """
                ## Sample draft
                Use the instructions and attachment text below to identify the required deliverable.

                ## Step-by-step explanation
                1. List the explicit requirements and the evidence supplied for each.
                2. Work through one requirement at a time and explain each choice.
                3. Check the result against the attachment and mark any assumptions for review.

                %s
                """.formatted(assignment.strip());
    }
}
