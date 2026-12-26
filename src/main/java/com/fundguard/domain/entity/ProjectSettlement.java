package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 工程结算送审、初审与审定台账。 */
@Getter
@Setter
@TableName("project_settlement")
public class ProjectSettlement {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String settlementNo;

    private Long projectId;

    private Long contractId;

    private Long acceptanceId;

    private BigDecimal submittedAmount;

    private BigDecimal prelimAmount;

    private BigDecimal approvedAmount;

    private BigDecimal retentionRate;

    private BigDecimal retentionAmount;

    private LocalDate retentionDueDate;

    private String auditFeedback;

    private Integer needAuditPush;

    private String auditPushStatus;

    private String status;

    private Long wfInstanceId;

    private String applicant;

    private LocalDateTime createdAt;

    private LocalDateTime approvedAt;

    private LocalDateTime updatedAt;
}
