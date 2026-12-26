package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fundguard.domain.enums.ContractStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 合同资金核心账本。 */
@Getter
@Setter
@TableName("contract_info")
public class ContractInfo {

    /** 合同主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 合同编号。 */
    private String contractNo;

    /** 合同名称。 */
    private String contractName;

    /** 所属项目。 */
    private Long projectId;

    /** 签约合作方。 */
    private Long counterpartyId;

    /** 主合同ID（补充协议时填写）。 */
    private Long parentContractId;

    /** 关联采购结果ID。 */
    private Long procurementId;

    /** 是否推送审计：0否 1是。 */
    private Integer needAuditPush;

    /** 审计推送状态：NONE/PENDING/SENT/FAILED。 */
    private String auditPushStatus;

    /** 关联合同会签流程实例ID。 */
    private Long wfInstanceId;

    /** 工程结算审定金额。 */
    private BigDecimal settledAmount;

    /** 质保金留存金额。 */
    private BigDecimal retentionAmount;

    /** 质保金到期日期。 */
    private LocalDate retentionDueDate;

    /** 合同原始金额，变更后仍保留。 */
    private BigDecimal originalAmount;

    /** 累计已通过的变更净额，核减为负。 */
    private BigDecimal changeAmount;

    /** 原始金额加累计变更，草稿仅为拟签金额。 */
    private BigDecimal currentAmount;

    /** 已占用尚未实付的申请金额。 */
    private BigDecimal frozenAmount;

    /** 财务累计实付。 */
    private BigDecimal paidAmount;

    /** 最高支付百分比，独立于合同账面余额。 */
    private BigDecimal maxPayRatio;

    /** 实际签约日，草稿可为空。 */
    private LocalDate signDate;

    /** 履约开始日。 */
    private LocalDate startDate;

    /** 履约结束日。 */
    private LocalDate endDate;

    /** 合同状态。 */
    private ContractStatus status;

    /** 合同乐观锁版本，防止并发写入覆盖余额。 */
    @Version
    private Integer version;

    /** 合同登记人。 */
    private String createdBy;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记，0 正常，1 已删除。 */
    @TableLogic
    private Integer deleted;

    /** 合同账面余额。能否继续申请还取决于合同状态与最高支付比例。 */
    public BigDecimal availableAmount() {
        return currentAmount.subtract(paidAmount).subtract(frozenAmount);
    }

    public BigDecimal maxPayAmount() {
        return currentAmount.multiply(maxPayRatio).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
    }
}
