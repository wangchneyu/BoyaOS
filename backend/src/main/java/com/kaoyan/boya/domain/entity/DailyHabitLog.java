package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.JsonNode;
import com.kaoyan.boya.config.JsonNodeTypeHandler;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@TableName(value = "daily_habit_log", autoResultMap = true)
public class DailyHabitLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private LocalDate studyDate;
    private String phaseCode;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode checklistJson;

    private Integer neuralReplayCount;
    private Integer englishStudySeconds;
    private Boolean brainDumpDone;
    private OffsetDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public LocalDate getStudyDate() { return studyDate; }
    public void setStudyDate(LocalDate studyDate) { this.studyDate = studyDate; }
    public String getPhaseCode() { return phaseCode; }
    public void setPhaseCode(String phaseCode) { this.phaseCode = phaseCode; }
    public JsonNode getChecklistJson() { return checklistJson; }
    public void setChecklistJson(JsonNode checklistJson) { this.checklistJson = checklistJson; }
    public Integer getNeuralReplayCount() { return neuralReplayCount; }
    public void setNeuralReplayCount(Integer neuralReplayCount) { this.neuralReplayCount = neuralReplayCount; }
    public Integer getEnglishStudySeconds() { return englishStudySeconds; }
    public void setEnglishStudySeconds(Integer englishStudySeconds) { this.englishStudySeconds = englishStudySeconds; }
    public Boolean getBrainDumpDone() { return brainDumpDone; }
    public void setBrainDumpDone(Boolean brainDumpDone) { this.brainDumpDone = brainDumpDone; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
