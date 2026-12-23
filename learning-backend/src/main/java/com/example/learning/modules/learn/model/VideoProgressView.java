package com.example.learning.modules.learn.model;

/**
 * 视频播放进度视图。
 */
public record VideoProgressView(double currentTime, double duration, boolean completed) {
}
