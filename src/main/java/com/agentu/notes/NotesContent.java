package com.agentu.notes;

import java.util.stream.Collectors;
import java.util.stream.Stream;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

record NotesContent(String overview, String concepts, String definitions, String example, String summary) {

    static NotesContent fromGenerated(String value, ObjectMapper json) {
        NotesContent content = json.readValue(value, NotesContent.class);
        if (content == null || Stream.of(content.overview, content.concepts, content.definitions,
                content.example, content.summary).anyMatch(text -> text == null || text.isBlank())) {
            throw new IllegalArgumentException("Generated notes are missing a section");
        }
        return content;
    }

    static NotesContent fromStored(String value, ObjectMapper json) {
        try {
            NotesContent content = json.readValue(value, NotesContent.class);
            if (content != null && content.overview != null && content.concepts != null
                    && content.definitions != null && content.example != null && content.summary != null) {
                return content;
            }
        } catch (JacksonException ignored) {
            // Notes saved before S2 can contain plain text.
        }
        return new NotesContent(value, "", "", "", "");
    }

    String studyText() {
        return Stream.of(overview, concepts, definitions, example, summary)
                .filter(text -> !text.isBlank())
                .collect(Collectors.joining("\n\n"));
    }
}
