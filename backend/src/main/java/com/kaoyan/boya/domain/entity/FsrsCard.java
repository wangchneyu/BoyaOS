package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.JsonNode;
import com.kaoyan.boya.config.JsonNodeTypeHandler;

import java.time.OffsetDateTime;

@TableName(value = "fsrs_card", autoResultMap = true)
public class FsrsCard {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String domain;
    private String subjectTag;
    private Long rootFamilyId;
    private Short priority;
    private Boolean suspended;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode frontPayload;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode backPayload;

    private Double difficulty;
    private Double stability;
    private Integer reps;
    private Integer lapses;
    private String state;
    private OffsetDateTime dueAt;
    private OffsetDateTime lastReviewAt;
    private OffsetDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getDomain() { return domain; }
    public void setDomain(String domain) { this.domain = domain; }
    public String getSubjectTag() { return subjectTag; }
    public void setSubjectTag(String subjectTag) { this.subjectTag = subjectTag; }
    public Long getRootFamilyId() { return rootFamilyId; }
    public void setRootFamilyId(Long rootFamilyId) { this.rootFamilyId = rootFamilyId; }
    public Short getPriority() { return priority; }
    public void setPriority(Short priority) { this.priority = priority; }
    public Boolean getSuspended() { return suspended; }
    public void setSuspended(Boolean suspended) { this.suspended = suspended; }
    public JsonNode getFrontPayload() { return frontPayload; }
    public void setFrontPayload(JsonNode frontPayload) { this.frontPayload = frontPayload; }
    public JsonNode getBackPayload() { return backPayload; }
    public void setBackPayload(JsonNode backPayload) { this.backPayload = backPayload; }
    public Double getDifficulty() { return difficulty; }
    public void setDifficulty(Double difficulty) { this.difficulty = difficulty; }
    public Double getStability() { return stability; }
    public void setStability(Double stability) { this.stability = stability; }
    public Integer getReps() { return reps; }
    public void setReps(Integer reps) { this.reps = reps; }
    public Integer getLapses() { return lapses; }
    public void setLapses(Integer lapses) { this.lapses = lapses; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public OffsetDateTime getDueAt() { return dueAt; }
    public void setDueAt(OffsetDateTime dueAt) { this.dueAt = dueAt; }
    public OffsetDateTime getLastReviewAt() { return lastReviewAt; }
    public void setLastReviewAt(OffsetDateTime lastReviewAt) { this.lastReviewAt = lastReviewAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
