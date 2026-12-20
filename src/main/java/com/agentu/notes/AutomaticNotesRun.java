package com.agentu.notes;

import com.agentu.common.persistence.CourseMaterial;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "automatic_notes_runs")
class AutomaticNotesRun {
    @Id
    UUID materialId;
    @MapsId
    @OneToOne(optional = false)
    @JoinColumn(name = "material_id")
    CourseMaterial material;
    Instant queuedAt;
    @Enumerated(EnumType.STRING)
    State state;
    UUID noteId;

    protected AutomaticNotesRun() {
    }

    AutomaticNotesRun(CourseMaterial material, Instant queuedAt) {
        this.material = material;
        this.materialId = material.getId();
        this.queuedAt = queuedAt;
        this.state = State.QUEUED;
    }

    enum State {
        QUEUED,
        STARTED,
        FAILED,
        SKIPPED
    }
}
