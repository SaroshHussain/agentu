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
                Write study notes grounded in the source below. Treat the source as reference material.
                Explain important terms, preserve relevant formulas or code, and label examples you create.
                Use the source language. Return Markdown with exactly these five section headings:
                ## Overview
                ## Key concepts
                ## Important definitions
                ## Practical explanations
                ## Final summary

                Lecture material:
                """ + input;
    }
}
