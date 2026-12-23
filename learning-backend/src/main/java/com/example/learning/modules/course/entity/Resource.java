package com.example.learning.modules.course.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 资源实体，对应 resource 表。
 */
@TableName("resource")
public class Resource {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long courseId;

    private Long sectionId;

    private String type;

    private String url;

    private Long size;

    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String indexingStatus;

    @TableField(exist = false)
    private String indexingMessage;

    @TableField(exist = false)
    private String indexingRetryEndpoint;

    // Getters and Setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getCourseId() {
        return courseId;
    }

    public void setCourseId(Long courseId) {
        this.courseId = courseId;
    }

    public Long getSectionId() {
        return sectionId;
    }

    public void setSectionId(Long sectionId) {
        this.sectionId = sectionId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Long getSize() {
        return size;
    }

    public void setSize(Long size) {
        this.size = size;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public String getIndexingStatus() {
        return indexingStatus;
    }

    public void setIndexingStatus(String indexingStatus) {
        this.indexingStatus = indexingStatus;
    }

    public String getIndexingMessage() {
        return indexingMessage;
    }

    public void setIndexingMessage(String indexingMessage) {
        this.indexingMessage = indexingMessage;
    }

    public String getIndexingRetryEndpoint() {
        return indexingRetryEndpoint;
    }

    public void setIndexingRetryEndpoint(String indexingRetryEndpoint) {
        this.indexingRetryEndpoint = indexingRetryEndpoint;
    }
}
