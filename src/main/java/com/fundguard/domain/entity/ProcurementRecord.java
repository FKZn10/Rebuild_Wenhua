package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 校内采购结果登记。 */
@Getter
@Setter
@TableName("procurement_record")
public class ProcurementRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String procNo;

    private Long projectId;

    private String title;

    private String procMethod;

    private Long winnerCounterpartyId;

    private BigDecimal dealAmount;

    private LocalDate dealDate;

    private String docRef;

    private String remark;

    private String status;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
