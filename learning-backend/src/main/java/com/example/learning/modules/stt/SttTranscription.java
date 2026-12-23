package com.example.learning.modules.stt;

public record SttTranscription(String text, boolean mock, long durationSeconds, long fileSize) {}
