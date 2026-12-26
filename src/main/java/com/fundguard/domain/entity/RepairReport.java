package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 校园修缮与设施升级申报台账。 */
@Getter
@Setter
@TableName("repair_report")
public class RepairReport {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String reportNo;

    private String title;

    private String buildingName;

    private String locationDetail;

    private String reporterDept;

    private String reporterName;

    private String reporterPhone;

    private BigDecimal estimatedAmount;

    private String description;

    private String routeType;

    private String triageRemark;

    private Long linkedContractId;

    private Long linkedProjectId;

    private String status;

    private String closeRemark;

    private LocalDateTime closedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
