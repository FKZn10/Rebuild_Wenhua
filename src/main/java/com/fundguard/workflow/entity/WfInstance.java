package com.fundguard.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 流程运行实例。 */
@Getter
@Setter
@TableName("wf_instance")
public class WfInstance {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String instanceNo;

    private Long definitionId;

    private String definitionCode;

    private String nodeSnapshot;

    private String bizType;

    private Long bizId;

    private String bizNo;

    private String title;

    private Long projectId;

    private BigDecimal amount;

    private BigDecimal initialAmount;

    private String status;

    private Integer currentStep;

    private String currentNodeName;

    private String initiatorId;

    private String initiatorName;

    private Integer needAuditPush;

    private String auditPushStatus;

    @Version
    private Integer version;

    private LocalDateTime createdAt;

    private LocalDateTime finishedAt;

    private LocalDateTime updatedAt;
}
