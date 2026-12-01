package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.JsonNode;
import com.kaoyan.boya.config.JsonNodeTypeHandler;

import java.time.OffsetDateTime;

@TableName(value = "knowledge_node", autoResultMap = true)
public class KnowledgeNode {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String subject;
    private String nodeCode;
    private String title;
    private String masteryStatus;

    @TableField(typeHandler = JsonNodeTypeHandler.class)
    private JsonNode summaryTags;

    private Double posX;
    private Double posY;
    private String noteMd;
    private OffsetDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getNodeCode() { return nodeCode; }
    public void setNodeCode(String nodeCode) { this.nodeCode = nodeCode; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getMasteryStatus() { return masteryStatus; }
    public void setMasteryStatus(String masteryStatus) { this.masteryStatus = masteryStatus; }
    public JsonNode getSummaryTags() { return summaryTags; }
    public void setSummaryTags(JsonNode summaryTags) { this.summaryTags = summaryTags; }
    public Double getPosX() { return posX; }
    public void setPosX(Double posX) { this.posX = posX; }
    public Double getPosY() { return posY; }
    public void setPosY(Double posY) { this.posY = posY; }
    public String getNoteMd() { return noteMd; }
    public void setNoteMd(String noteMd) { this.noteMd = noteMd; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
