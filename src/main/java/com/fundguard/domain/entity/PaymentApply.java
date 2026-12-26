package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fundguard.domain.enums.PayStage;
import com.fundguard.domain.enums.PaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 合同付款申请单。 */
@Getter
@Setter
@TableName("payment_apply")
public class PaymentApply {

    /** 付款申请主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 付款申请单号。 */
    private String applyNo;

    /** 同一次申请重试时复用的幂等键。 */
    private String idempotencyKey;

    /** 付款所属合同。 */
    private Long contractId;

    /** 申请所属项目，须与合同一致。 */
    private Long projectId;

    /** 收款合作方，须与合同一致。 */
    private Long counterpartyId;

    /** 付款阶段。 */
    private PayStage payStage;

    /** 本次申请金额，必须大于零。 */
    private BigDecimal applyAmount;

    /** 投控核定金额（默认等于申请金额）。 */
    private BigDecimal approvedAmount;

    /** 本次核减金额。 */
    private BigDecimal deductAmount;

    /** 核减理由。 */
    private String deductReason;

    /** 资金来源：FISCAL 财政拨款 / SELF_FUNDED 学校自筹。 */
    private String fundSource;

    /** 是否为结算款：0否 1是。 */
    private Integer isSettlement;

    /** 是否推送审计：0否 1是。 */
    private Integer needAuditPush;

    /** 审计推送状态：NONE/PENDING/SENT/FAILED。 */
    private String auditPushStatus;

    /** 关联付款会签流程实例ID。 */
    private Long wfInstanceId;

    /** 发票号码。 */
    private String invoiceNo;

    /** 申请说明。 */
    private String remark;

    /** 申请状态。 */
    private PaymentStatus status;

    /** 申请人。 */
    private String applicant;

    /** 审批人。 */
    private String approver;

    /** 审批意见。 */
    private String approveRemark;

    /** 作出审批决定的时间。 */
    private LocalDateTime approvedAt;

    /** 财务实际付款时间。 */
    private LocalDateTime paidAt;

    /** 实付凭证号。 */
    private String voucherNo;

    /** 付款单乐观锁版本，防止并发处理同一申请。 */
    @Version
    private Integer version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;

    /** 当前有效冻结/待付金额：核定金额不为空时以核定金额为准，否则为申请金额。 */
    public BigDecimal effectiveAmount() {
        return approvedAmount != null ? approvedAmount : applyAmount;
    }
}
