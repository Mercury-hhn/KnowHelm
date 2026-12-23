package com.example.learning.modules.learn.service;

/** Immutable identity only: the worker reloads the committed baseline. */
public record LearningPathRerankRequested(Long pathId, Long userId, Long courseId) { }
