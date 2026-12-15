package com.agentu.common.persistence;

/** The Gmail envelope's origin, independent of the AI extraction result. */
public enum JobMessageSource {
    EMAIL,
    CONVERSATION,
    UNAVAILABLE
}
