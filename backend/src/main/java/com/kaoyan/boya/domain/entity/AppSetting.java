package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@TableName("app_setting")
public class AppSetting {
    @TableId
    private Long id;
    private String targetSchool;
    private LocalDate examDate;
    private Boolean bufferMode;
    private Integer dailyNewLimit;
    private Integer bufferReviewCap;
    private String heatmapTheme;
    private String llmBaseUrl;
    private String llmModel;
    private String llmProxyHost;
    private Integer llmProxyPort;
    private String cityName;
    private Double cityLat;
    private Double cityLon;
    private Boolean shareJournalMoodWithAgent;
    private OffsetDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTargetSchool() { return targetSchool; }
    public void setTargetSchool(String targetSchool) { this.targetSchool = targetSchool; }
    public LocalDate getExamDate() { return examDate; }
    public void setExamDate(LocalDate examDate) { this.examDate = examDate; }
    public Boolean getBufferMode() { return bufferMode; }
    public void setBufferMode(Boolean bufferMode) { this.bufferMode = bufferMode; }
    public Integer getDailyNewLimit() { return dailyNewLimit; }
    public void setDailyNewLimit(Integer dailyNewLimit) { this.dailyNewLimit = dailyNewLimit; }
    public Integer getBufferReviewCap() { return bufferReviewCap; }
    public void setBufferReviewCap(Integer bufferReviewCap) { this.bufferReviewCap = bufferReviewCap; }
    public String getHeatmapTheme() { return heatmapTheme; }
    public void setHeatmapTheme(String heatmapTheme) { this.heatmapTheme = heatmapTheme; }
    public String getLlmBaseUrl() { return llmBaseUrl; }
    public void setLlmBaseUrl(String llmBaseUrl) { this.llmBaseUrl = llmBaseUrl; }
    public String getLlmModel() { return llmModel; }
    public void setLlmModel(String llmModel) { this.llmModel = llmModel; }
    public String getLlmProxyHost() { return llmProxyHost; }
    public void setLlmProxyHost(String llmProxyHost) { this.llmProxyHost = llmProxyHost; }
    public Integer getLlmProxyPort() { return llmProxyPort; }
    public void setLlmProxyPort(Integer llmProxyPort) { this.llmProxyPort = llmProxyPort; }
    public String getCityName() { return cityName; }
    public void setCityName(String cityName) { this.cityName = cityName; }
    public Double getCityLat() { return cityLat; }
    public void setCityLat(Double cityLat) { this.cityLat = cityLat; }
    public Double getCityLon() { return cityLon; }
    public void setCityLon(Double cityLon) { this.cityLon = cityLon; }
    public Boolean getShareJournalMoodWithAgent() { return shareJournalMoodWithAgent; }
    public void setShareJournalMoodWithAgent(Boolean shareJournalMoodWithAgent) { this.shareJournalMoodWithAgent = shareJournalMoodWithAgent; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
