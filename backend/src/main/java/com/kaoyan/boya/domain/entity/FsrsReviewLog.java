package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

@TableName("fsrs_review_log")
public class FsrsReviewLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long cardId;
    private Short rating;
    private Double elapsedDays;
    private Double scheduledDays;
    private String stateBefore;
    private String stateAfter;
    private String sessionMode;
    private OffsetDateTime reviewedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCardId() { return cardId; }
    public void setCardId(Long cardId) { this.cardId = cardId; }
    public Short getRating() { return rating; }
    public void setRating(Short rating) { this.rating = rating; }
    public Double getElapsedDays() { return elapsedDays; }
    public void setElapsedDays(Double elapsedDays) { this.elapsedDays = elapsedDays; }
    public Double getScheduledDays() { return scheduledDays; }
    public void setScheduledDays(Double scheduledDays) { this.scheduledDays = scheduledDays; }
    public String getStateBefore() { return stateBefore; }
    public void setStateBefore(String stateBefore) { this.stateBefore = stateBefore; }
    public String getStateAfter() { return stateAfter; }
    public void setStateAfter(String stateAfter) { this.stateAfter = stateAfter; }
    public String getSessionMode() { return sessionMode; }
    public void setSessionMode(String sessionMode) { this.sessionMode = sessionMode; }
    public OffsetDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(OffsetDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
}
