package com.agentu.common.event;

import java.util.Objects;
import java.util.UUID;

public record NewMaterialEvent(UUID userId, UUID materialId) {

    public NewMaterialEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(materialId, "materialId");
    }
}
