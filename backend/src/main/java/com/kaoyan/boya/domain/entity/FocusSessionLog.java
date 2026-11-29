package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@TableName("focus_session_log")
public class FocusSessionLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private LocalDate studyDate;
    private String phaseCode;
    private String subject;
    private Integer durationMinutes;
    private String qualityMode;
    private Boolean restCompleted;
    private Boolean isBackfill;
    private String status;
    private OffsetDateTime startedAt;
    private OffsetDateTime completedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public LocalDate getStudyDate() { return studyDate; }
    public void setStudyDate(LocalDate studyDate) { this.studyDate = studyDate; }
    public String getPhaseCode() { return phaseCode; }
    public void setPhaseCode(String phaseCode) { this.phaseCode = phaseCode; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public Integer getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(Integer durationMinutes) { this.durationMinutes = durationMinutes; }
    public String getQualityMode() { return qualityMode; }
    public void setQualityMode(String qualityMode) { this.qualityMode = qualityMode; }
    public Boolean getRestCompleted() { return restCompleted; }
    public void setRestCompleted(Boolean restCompleted) { this.restCompleted = restCompleted; }
    public Boolean getIsBackfill() { return isBackfill; }
    public void setIsBackfill(Boolean backfill) { isBackfill = backfill; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public OffsetDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(OffsetDateTime startedAt) { this.startedAt = startedAt; }
    public OffsetDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(OffsetDateTime completedAt) { this.completedAt = completedAt; }
}
