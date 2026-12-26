package com.fundguard.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 待办与会签任务。 */
@Getter
@Setter
@TableName("wf_task")
public class WfTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long instanceId;

    private Long nodeId;

    private Integer stepOrder;

    private String nodeCode;

    private String nodeName;

    private String approvalMode;

    private String assigneeRole;

    private String assigneeUserId;

    private String assigneeName;

    private String status;

    private String actionComment;

    private String editableFields;

    private String fieldPayload;

    private Integer readFlag;

    @Version
    private Integer version;

    private LocalDateTime createdAt;

    private LocalDateTime handledAt;
}
