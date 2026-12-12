package com.agentu.ai;

import org.springframework.stereotype.Component;

@Component
class NotesStrategy implements TaskStrategy {

    static final String MATERIAL_HEADING = "Lecture material:\n";

    @Override
    public TaskType type() {
        return TaskType.NOTES;
    }

    @Override
    public String prompt(String input) {
        return """
                Write study notes grounded in the lecture material below. Return a JSON object with
                five non-empty string fields: overview, concepts, definitions, example, and summary.

                """ + MATERIAL_HEADING + input;
    }
}
