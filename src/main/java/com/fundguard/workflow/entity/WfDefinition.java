package com.fundguard.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 审批与会签流程模板。 */
@Getter
@Setter
@TableName("wf_definition")
public class WfDefinition {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String name;

    private String bizType;

    private Integer version;

    private Integer active;

    private String description;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
