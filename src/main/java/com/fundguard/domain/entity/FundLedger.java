package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fundguard.domain.enums.LedgerBizType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 合同资金流水，仅追加。 */
@Getter
@Setter
@TableName("fund_ledger")
public class FundLedger {

    /** 流水主键，同秒入账时按此排序。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 资金流水号。 */
    private String ledgerNo;

    /** 所属项目。 */
    private Long projectId;

    /** 所属合同。 */
    private Long contractId;

    /** 触发记账的业务动作。 */
    private LedgerBizType bizType;

    /** 合同、变更或付款单号。 */
    private String bizNo;

    /** 动作金额，变更带符号，审批通过不移款记零。 */
    private BigDecimal deltaAmount;

    /** 记账前冻结额。 */
    private BigDecimal beforeFrozen;

    /** 记账后冻结额。 */
    private BigDecimal afterFrozen;

    /** 记账前累计实付。 */
    private BigDecimal beforePaid;

    /** 记账后累计实付。 */
    private BigDecimal afterPaid;

    /** 记账前合同账面余额。 */
    private BigDecimal beforeAvailable;

    /** 记账后合同账面余额。 */
    private BigDecimal afterAvailable;

    /** 经办人。 */
    private String operator;

    /** 入账说明。 */
    private String remark;

    /** 入账时间。 */
    private LocalDateTime createdAt;
}
