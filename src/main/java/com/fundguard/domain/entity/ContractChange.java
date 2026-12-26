package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fundguard.domain.enums.ChangeStatus;
import com.fundguard.domain.enums.ChangeType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 合同变更签证与金额快照。 */
@Getter
@Setter
@TableName("contract_change")
public class ContractChange {

    /** 变更主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 变更单号。 */
    private String changeNo;

    /** 所属合同。 */
    private Long contractId;

    /** 变更类别。 */
    private ChangeType changeType;

    /** 本次调整额，增补为正，核减为负。 */
    private BigDecimal changeAmount;

    /** 变更前合同金额快照。 */
    private BigDecimal beforeAmount;

    /** 变更后合同金额快照。 */
    private BigDecimal afterAmount;

    /** 是否价格签证：0否 1是。 */
    private Integer isPriceVisa;

    /** 投控核定测算金额。 */
    private BigDecimal assessedAmount;

    /** 是否需审计审定：0否 1是。 */
    private Integer needAuditConfirm;

    /** 关联变更会签流程实例ID。 */
    private Long wfInstanceId;

    /** 变更依据。 */
    private String reason;

    /** 变更审批状态。 */
    private ChangeStatus status;

    /** 申请人。 */
    private String applicant;

    /** 审批人。 */
    private String approver;

    /** 作出审批决定的时间。 */
    private LocalDateTime approvedAt;

    /** 变更单乐观锁版本，防止重复审批。 */
    @Version
    private Integer version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
