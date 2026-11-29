package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.JsonNode;
import com.kaoyan.boya.config.JsonNodeTypeHandler;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@TableName(value = "daily_journal", autoResultMap = true)
public class DailyJournal {
    @TableId(type = IdType.AUTO)
    private Long id;
    private LocalDate entryDate;
    private String title;
    private String content;
    private Short moodScore;
    private Short energyScore;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode studySnapshot;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode dietPayload;

    private OffsetDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public LocalDate getEntryDate() { return entryDate; }
    public void setEntryDate(LocalDate entryDate) { this.entryDate = entryDate; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public Short getMoodScore() { return moodScore; }
    public void setMoodScore(Short moodScore) { this.moodScore = moodScore; }
    public Short getEnergyScore() { return energyScore; }
    public void setEnergyScore(Short energyScore) { this.energyScore = energyScore; }
    public JsonNode getStudySnapshot() { return studySnapshot; }
    public void setStudySnapshot(JsonNode studySnapshot) { this.studySnapshot = studySnapshot; }
    public JsonNode getDietPayload() { return dietPayload; }
    public void setDietPayload(JsonNode dietPayload) { this.dietPayload = dietPayload; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
