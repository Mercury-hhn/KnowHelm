package com.example.learning.ai.controller;

import java.util.List;

public record GroundedAnswerError(
    String errorCode,
    String message,
    List<String> fields
) {}
