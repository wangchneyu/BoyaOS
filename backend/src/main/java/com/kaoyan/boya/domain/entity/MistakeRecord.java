package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

@TableName("mistake_record")
public class MistakeRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String subject; // MATH / CS408 / ENGLISH / POLITICS
    private Long knowledgeNodeId;
    private String title;
    private String questionText;
    private String mistakeReason; // CONCEPT_GAP / CALC_ERROR / METHOD_STUCK / TRAP
    private String solutionNote;
    private String sourceBook;
    private Short masteryLevel; // 0=待重刷, 1=一刷订正, 2=已拿下
    private Integer reviewCount;
    private OffsetDateTime nextReviewAt;
    private OffsetDateTime lastReviewedAt;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public Long getKnowledgeNodeId() { return knowledgeNodeId; }
    public void setKnowledgeNodeId(Long knowledgeNodeId) { this.knowledgeNodeId = knowledgeNodeId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getQuestionText() { return questionText; }
    public void setQuestionText(String questionText) { this.questionText = questionText; }
    public String getMistakeReason() { return mistakeReason; }
    public void setMistakeReason(String mistakeReason) { this.mistakeReason = mistakeReason; }
    public String getSolutionNote() { return solutionNote; }
    public void setSolutionNote(String solutionNote) { this.solutionNote = solutionNote; }
    public String getSourceBook() { return sourceBook; }
    public void setSourceBook(String sourceBook) { this.sourceBook = sourceBook; }
    public Short getMasteryLevel() { return masteryLevel; }
    public void setMasteryLevel(Short masteryLevel) { this.masteryLevel = masteryLevel; }
    public Integer getReviewCount() { return reviewCount; }
    public void setReviewCount(Integer reviewCount) { this.reviewCount = reviewCount; }
    public OffsetDateTime getNextReviewAt() { return nextReviewAt; }
    public void setNextReviewAt(OffsetDateTime nextReviewAt) { this.nextReviewAt = nextReviewAt; }
    public OffsetDateTime getLastReviewedAt() { return lastReviewedAt; }
    public void setLastReviewedAt(OffsetDateTime lastReviewedAt) { this.lastReviewedAt = lastReviewedAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
