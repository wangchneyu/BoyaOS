package com.kaoyan.boya.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

@TableName("root_family")
public class RootFamily {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String rootText;
    private String coreMeaning;
    private String logicNote;
    private OffsetDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRootText() { return rootText; }
    public void setRootText(String rootText) { this.rootText = rootText; }
    public String getCoreMeaning() { return coreMeaning; }
    public void setCoreMeaning(String coreMeaning) { this.coreMeaning = coreMeaning; }
    public String getLogicNote() { return logicNote; }
    public void setLogicNote(String logicNote) { this.logicNote = logicNote; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
