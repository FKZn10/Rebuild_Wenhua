package com.fundguard.workflow.port;

import java.util.Map;

/**
 * 业务单据对会签引擎的事务内回调。
 * 会签引擎不触碰任何金额计算，在节点字段提交、终审通过、驳回、退回时调用对应业务域的回调实现。
 */
public interface WorkflowBizCallback {

    /** 支持的 biz_type，例如 CONTRACT_SIGN / CONTRACT_CHANGE / PAYMENT_APPLY / SETTLEMENT_APPROVAL / SITE_ENTRY / SITE_PERMIT / COMPLETION_ACCEPTANCE */
    String supportedBizType();

    /** 节点审批人填写了本节点允许编辑的业务字段（如投控测算金额、核定金额与核减理由、初审金额）时回调 */
    default void onNodeFieldUpdate(long bizId, String nodeCode, Map<String, Object> fields, String operator) {
    }

    /** 全部必需审批与会签节点通过时，在同一数据库事务内回调 */
    void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields);

    /** 任一必签人驳回（含并行会签一票否决）时回调 */
    void onRejected(long bizId, String operator, String comment);

    /** 退回发起人重填或作废时回调（付款类单据须释放冻结额度） */
    default void onReturnedToInitiator(long bizId, String operator, String comment) {
        onRejected(bizId, operator, comment);
    }

    /** 退回上一节点补资料且金额不变时回调（付款类单据保留冻结额度） */
    default void onReturnedToPrevious(long bizId, String operator, String comment, Map<String, Object> retainedFields) {
    }
}
