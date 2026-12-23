package com.example.learning.modules.search.model;

/** Minimal navigation result; never includes submission contents or user contact details. */
public record SearchResult(Long id, String type, String title, String description, Long courseId) {
}
