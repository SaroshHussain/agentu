package com.agentu.ai;

import org.springframework.stereotype.Component;

@Component
class JobExtractStrategy implements TaskStrategy {

    @Override
    public TaskType type() {
        return TaskType.JOB_EXTRACT;
    }

    @Override
    public String prompt(String input) {
        return """
                Determine whether the email describes a job opening. For a job opening, extract the
                role, company, location, type, requirements, skills, and application link where given.
                Indicate when the email contains no job opening and do not invent missing fields.

                Email:
                """ + input;
    }
}
