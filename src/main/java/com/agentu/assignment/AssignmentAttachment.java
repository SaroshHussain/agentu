package com.agentu.assignment;

/** A resource linked directly from a Google Classroom coursework post. */
public record AssignmentAttachment(String title, String contentType, String url, String driveId) {
}
