package com.fundguard.construction.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 工程竣工联合验收与整改销项。 */
@Getter
@Setter
@TableName("completion_acceptance")
public class CompletionAcceptance {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String acceptanceNo;

    private Long projectId;

    private Long contractId;

    private Long repairId;

    private LocalDate acceptanceDate;

    private String scopeSummary;

    private String rectifications;

    private String conclusion;

    private Integer hazardClosed;

    private String status;

    private Long wfInstanceId;

    private String applicant;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
