package com.agentu.notes;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "automatic_notes_rules")
class AutomaticNotesRule {
    @Id
    UUID courseId;
    boolean enabled;

    protected AutomaticNotesRule() {
    }

    AutomaticNotesRule(UUID courseId) {
        this.courseId = courseId;
    }
}
