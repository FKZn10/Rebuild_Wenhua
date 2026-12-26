package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fundguard.domain.enums.ApprovalAction;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 变更与付款审批轨迹。 */
@Getter
@Setter
@TableName("approval_record")
public class ApprovalRecord {

    /** 审批轨迹主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 单据类型，CONTRACT_CHANGE 或 PAYMENT_APPLY。 */
    private String bizType;

    /** 单据主键，需结合类型定位。 */
    private Long bizId;

    /** 业务单号。 */
    private String bizNo;

    /** 操作动作。 */
    private ApprovalAction action;

    /** 动作前状态。 */
    private String fromStatus;

    /** 动作后状态。 */
    private String toStatus;

    /** 操作人。 */
    private String operator;

    /** 操作说明。 */
    private String comment;

    /** 操作时间。 */
    private LocalDateTime createdAt;
}
