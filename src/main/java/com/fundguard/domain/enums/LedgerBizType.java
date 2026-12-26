package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 资金流水动作。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum LedgerBizType {
    CONTRACT_SIGN("合同签约"),
    CHANGE_APPROVE("变更生效"),
    PAY_FREEZE("申请冻结"),
    PAY_UNFREEZE("释放冻结"),
    PAY_APPROVE("付款审批通过"),
    PAY_SETTLE("财务实付");

    private final String label;
}
