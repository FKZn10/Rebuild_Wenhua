package com.fundguard.service;

import com.fundguard.domain.dto.Requests.ActivateContract;
import com.fundguard.domain.dto.Requests.AssessPayment;
import com.fundguard.domain.dto.Requests.ReviewChange;
import com.fundguard.domain.dto.Requests.ReviewPayment;
import com.fundguard.domain.enums.ApprovalAction;
import com.fundguard.workflow.port.WorkflowBizCallback;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * 资金与合约域的 4 个会签引擎业务回调。
 * 会签引擎不触碰任何金额计算，所有台账、冻结、核减差额释放与结算审定均由此收口到统一算账服务。
 */
@Configuration
public class CampusWorkflowCallbacks {

    @Bean
    public WorkflowBizCallback contractSignCallback(ContractService contractService) {
        return new WorkflowBizCallback() {
            @Override
            public String supportedBizType() {
                return "CONTRACT_SIGN";
            }

            @Override
            public void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields) {
                contractService.activateFromWorkflow(bizId, new ActivateContract(operator, LocalDate.now()));
                contractService.recordSignOutcome(bizId, ApprovalAction.APPROVE, "ACTIVE", operator, comment);
            }

            @Override
            public void onRejected(long bizId, String operator, String comment) {
                contractService.recordSignOutcome(bizId, ApprovalAction.REJECT, "DRAFT", operator, comment);
            }

            @Override
            public void onReturnedToInitiator(long bizId, String operator, String comment) {
                contractService.recordSignOutcome(bizId, ApprovalAction.RETURN, "DRAFT", operator, comment);
            }
        };
    }

    @Bean
    public WorkflowBizCallback contractChangeCallback(ContractChangeService contractChangeService) {
        return new WorkflowBizCallback() {
            @Override
            public String supportedBizType() {
                return "CONTRACT_CHANGE";
            }

            @Override
            public void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields) {
                contractChangeService.approveFromWorkflow(bizId, new ReviewChange(operator, comment), aggregatedFields);
            }

            @Override
            public void onRejected(long bizId, String operator, String comment) {
                contractChangeService.rejectFromWorkflow(bizId, new ReviewChange(operator, comment));
            }

            @Override
            public void onReturnedToInitiator(long bizId, String operator, String comment) {
                contractChangeService.rejectFromWorkflow(bizId, new ReviewChange(operator, comment));
            }
        };
    }

    @Bean
    public WorkflowBizCallback paymentApplyCallback(PaymentApplyService paymentApplyService) {
        return new WorkflowBizCallback() {
            @Override
            public String supportedBizType() {
                return "PAYMENT_APPLY";
            }

            @Override
            public void onNodeFieldUpdate(long bizId, String nodeCode, Map<String, Object> fields, String operator) {
                if (fields == null || fields.isEmpty()) {
                    return;
                }
                Object approvedObj = fields.get("approvedAmount");
                if (approvedObj != null && !approvedObj.toString().isBlank()) {
                    BigDecimal approved = approvedObj instanceof BigDecimal bd
                            ? bd
                            : new BigDecimal(approvedObj.toString().trim());
                    String reason = fields.get("deductReason") == null ? null : fields.get("deductReason").toString();
                    paymentApplyService.assessFromWorkflow(bizId, new AssessPayment(approved, reason, operator));
                }
            }

            @Override
            public void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields) {
                if (aggregatedFields.get("fundSource") != null) {
                    paymentApplyService.updateFundSource(bizId, aggregatedFields.get("fundSource").toString());
                }
                paymentApplyService.reviewFromWorkflow(bizId, true, new ReviewPayment(operator, comment));
            }

            @Override
            public void onRejected(long bizId, String operator, String comment) {
                paymentApplyService.reviewFromWorkflow(bizId, false, new ReviewPayment(operator, comment));
            }

            @Override
            public void onReturnedToInitiator(long bizId, String operator, String comment) {
                paymentApplyService.reviewFromWorkflow(bizId, false, new ReviewPayment(operator, comment));
            }

            @Override
            public void onReturnedToPrevious(long bizId, String operator, String comment, Map<String, Object> retainedFields) {
                paymentApplyService.recordReturnToPrevious(bizId, operator, comment);
            }
        };
    }

    @Bean
    public WorkflowBizCallback settlementApprovalCallback(SettlementService settlementService) {
        return new WorkflowBizCallback() {
            @Override
            public String supportedBizType() {
                return "SETTLEMENT_APPROVAL";
            }

            @Override
            public void onNodeFieldUpdate(long bizId, String nodeCode, Map<String, Object> fields, String operator) {
                if (fields.containsKey("prelimAmount")) settlementService.recordPrelim(bizId, fields);
            }

            @Override
            public void onReturnedToPrevious(long bizId, String operator, String comment, Map<String, Object> retainedFields) {
                settlementService.recordPrelim(bizId, retainedFields);
            }

            @Override
            public void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields) {
                settlementService.finalizeFromWorkflow(bizId, aggregatedFields);
            }

            @Override
            public void onRejected(long bizId, String operator, String comment) {
                settlementService.reject(bizId, comment);
            }

            @Override
            public void onReturnedToInitiator(long bizId, String operator, String comment) {
                settlementService.reject(bizId, comment);
            }
        };
    }
}
