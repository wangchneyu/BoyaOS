package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.JsonNode;
import com.kaoyan.boya.config.JsonNodeTypeHandler;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@TableName(value = "study_phase_config", autoResultMap = true)
public class StudyPhaseConfig {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String phaseCode;
    private String phaseName;
    private Integer sortOrder;
    private LocalDate startDate;
    private LocalDate endDate;
    private Double targetRetention;
    private Integer focusMinutes;
    private Integer breakMinutes;
    private String description;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode scheduleTemplate;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode enabledModules;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode defaultChecklist;

    private Boolean isManualActive;
    private OffsetDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPhaseCode() { return phaseCode; }
    public void setPhaseCode(String phaseCode) { this.phaseCode = phaseCode; }
    public String getPhaseName() { return phaseName; }
    public void setPhaseName(String phaseName) { this.phaseName = phaseName; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public Double getTargetRetention() { return targetRetention; }
    public void setTargetRetention(Double targetRetention) { this.targetRetention = targetRetention; }
    public Integer getFocusMinutes() { return focusMinutes; }
    public void setFocusMinutes(Integer focusMinutes) { this.focusMinutes = focusMinutes; }
    public Integer getBreakMinutes() { return breakMinutes; }
    public void setBreakMinutes(Integer breakMinutes) { this.breakMinutes = breakMinutes; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public JsonNode getScheduleTemplate() { return scheduleTemplate; }
    public void setScheduleTemplate(JsonNode scheduleTemplate) { this.scheduleTemplate = scheduleTemplate; }
    public JsonNode getEnabledModules() { return enabledModules; }
    public void setEnabledModules(JsonNode enabledModules) { this.enabledModules = enabledModules; }
    public JsonNode getDefaultChecklist() { return defaultChecklist; }
    public void setDefaultChecklist(JsonNode defaultChecklist) { this.defaultChecklist = defaultChecklist; }
    public Boolean getIsManualActive() { return isManualActive; }
    public void setIsManualActive(Boolean manualActive) { isManualActive = manualActive; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
