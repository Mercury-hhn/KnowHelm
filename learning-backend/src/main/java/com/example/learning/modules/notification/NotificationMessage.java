package com.example.learning.modules.notification;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * 实时通知消息体。
 */
public class NotificationMessage {

    /** 唯一标识符（用于持久化和去重） */
    private String id;

    /** 兼容旧版的Long类型ID */
    private Long refId;

    /** NOTICE / ASSIGNMENT / GRADE / REMINDER / SYSTEM */
    private String type;

    private String title;

    private String content;

    /** 跳转链接 */
    private String link;

    /** 发送者ID */
    private Long senderId;

    /** 发送者名称 */
    private String senderName;

    /** 重要程度 0-普通 1-重要 2-紧急 */
    private Integer importance;

    /** ISO 8601 格式时间戳（用于持久化） */
    private String timestamp;

    /** 已读状态 */
    private boolean read;

    private LocalDateTime createdAt;

    // Getters and Setters
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public Long getRefId() {
        return refId;
    }

    public void setRefId(Long refId) {
        this.refId = refId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getLink() {
        return link;
    }

    public void setLink(String link) {
        this.link = link;
    }

    public Long getSenderId() {
        return senderId;
    }

    public void setSenderId(Long senderId) {
        this.senderId = senderId;
    }

    public String getSenderName() {
        return senderName;
    }

    public void setSenderName(String senderName) {
        this.senderName = senderName;
    }

    public Integer getImportance() {
        return importance;
    }

    public void setImportance(Integer importance) {
        this.importance = importance;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public boolean isRead() {
        return read;
    }

    public void setRead(boolean read) {
        this.read = read;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    private static NotificationMessage create() {
        NotificationMessage msg = new NotificationMessage();
        msg.setId(java.util.UUID.randomUUID().toString());
        msg.setTimestamp(Instant.now().toString());
        msg.setRead(false);
        msg.setCreatedAt(LocalDateTime.now());
        return msg;
    }

    public static NotificationMessage notice(Long refId, String title, String content, Long id) {
        NotificationMessage msg = create();
        msg.setType("NOTICE");
        msg.setTitle(title);
        msg.setContent(content);
        msg.setRefId(refId);
        msg.setLink("/notices");
        msg.setImportance(0);
        return msg;
    }

    public static NotificationMessage assignment(Long refId, String title, Long id) {
        NotificationMessage msg = create();
        msg.setType("ASSIGNMENT");
        msg.setTitle("新作业: " + title);
        msg.setContent("您有一份新作业需要完成");
        msg.setRefId(refId);
        msg.setLink("/assignments/" + refId);
        msg.setImportance(1);
        return msg;
    }

    public static NotificationMessage grade(Long submissionId, String assignmentTitle, Integer score) {
        NotificationMessage msg = create();
        msg.setType("GRADE");
        msg.setTitle("成绩发布: " + assignmentTitle);
        msg.setContent("您的作业已批改，得分: " + score);
        msg.setRefId(submissionId);
        msg.setLink("/submissions/" + submissionId);
        msg.setImportance(1);
        return msg;
    }

    public static NotificationMessage deadline(Long assignmentId, String title, String remainingTime) {
        NotificationMessage msg = create();
        msg.setType("REMINDER");
        msg.setTitle("截止提醒: " + title);
        msg.setContent("作业将于 " + remainingTime + " 后截止");
        msg.setRefId(assignmentId);
        msg.setLink("/assignments/" + assignmentId);
        msg.setImportance(2);
        return msg;
    }
}

