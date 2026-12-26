package com.fundguard.construction.service;

import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.construction.mapper.CompletionAcceptanceMapper;
import com.fundguard.construction.mapper.SiteEntryApplyMapper;
import com.fundguard.construction.mapper.SitePermitApplyMapper;
import com.fundguard.service.Checks;
import com.fundguard.workflow.port.WorkflowBizCallback;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 施工过程管理 3 类单据的会签事务回调实现（独立于 SiteOperationService，避免与流程引擎形成循环依赖）。
 */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class SiteWorkflowCallbacks {

    private static final Set<String> VALID_CONCLUSIONS = Set.of("PASS", "RECTIFY");

    private final SiteEntryApplyMapper entryMapper;
    private final SitePermitApplyMapper permitMapper;
    private final CompletionAcceptanceMapper acceptanceMapper;

    @Bean
    public WorkflowBizCallback siteEntryWorkflowCallback() {
        return new WorkflowBizCallback() {
            @Override
            public String supportedBizType() {
                return "SITE_ENTRY";
            }

            @Override
            public void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields) {
                var entity = Checks.requireFound(entryMapper.selectById(bizId), "入校申请单");
                entity.setStatus("APPROVED");
                entity.setUpdatedAt(null);
                Checks.requireUpdated(entryMapper.updateById(entity));
            }

            @Override
            public void onRejected(long bizId, String operator, String comment) {
                var entity = Checks.requireFound(entryMapper.selectById(bizId), "入校申请单");
                entity.setStatus("REJECTED");
                entity.setUpdatedAt(null);
                Checks.requireUpdated(entryMapper.updateById(entity));
            }
        };
    }

    @Bean
    public WorkflowBizCallback sitePermitWorkflowCallback() {
        return new WorkflowBizCallback() {
            @Override
            public String supportedBizType() {
                return "SITE_PERMIT";
            }

            @Override
            public void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields) {
                var entity = Checks.requireFound(permitMapper.selectById(bizId), "施工许可单");
                entity.setStatus("APPROVED");
                entity.setUpdatedAt(null);
                Checks.requireUpdated(permitMapper.updateById(entity));
            }

            @Override
            public void onRejected(long bizId, String operator, String comment) {
                var entity = Checks.requireFound(permitMapper.selectById(bizId), "施工许可单");
                entity.setStatus("REJECTED");
                entity.setUpdatedAt(null);
                Checks.requireUpdated(permitMapper.updateById(entity));
            }
        };
    }

    @Bean
    public WorkflowBizCallback completionAcceptanceWorkflowCallback() {
        return new WorkflowBizCallback() {
            @Override
            public String supportedBizType() {
                return "COMPLETION_ACCEPTANCE";
            }

            @Override
            public void onNodeFieldUpdate(long bizId, String nodeCode, Map<String, Object> fields, String operator) {
                if (fields == null || fields.isEmpty()) {
                    return;
                }
                var entity = Checks.requireFound(acceptanceMapper.selectById(bizId), "竣工验收单");
                boolean dirty = false;
                if (fields.containsKey("conclusion") && fields.get("conclusion") != null) {
                    String conclusion = String.valueOf(fields.get("conclusion")).strip().toUpperCase(Locale.ROOT);
                    if (!VALID_CONCLUSIONS.contains(conclusion)) {
                        throw new BizException(ErrorCode.INVALID_ARGUMENT, "无效的验收结论：" + conclusion);
                    }
                    entity.setConclusion(conclusion);
                    dirty = true;
                }
                if (fields.containsKey("rectifications") && fields.get("rectifications") != null) {
                    String rect = String.valueOf(fields.get("rectifications")).strip();
                    entity.setRectifications(rect.length() > 500 ? rect.substring(0, 500) : rect);
                    dirty = true;
                }
                if (dirty) {
                    entity.setUpdatedAt(null);
                    Checks.requireUpdated(acceptanceMapper.updateById(entity));
                }
            }

            @Override
            public void onApproved(long bizId, String operator, String comment, Map<String, Object> aggregatedFields) {
                var entity = Checks.requireFound(acceptanceMapper.selectById(bizId), "竣工验收单");
                if (aggregatedFields != null) {
                    if (aggregatedFields.get("conclusion") != null) {
                        String conclusion = String.valueOf(aggregatedFields.get("conclusion"))
                                .strip().toUpperCase(Locale.ROOT);
                        if (VALID_CONCLUSIONS.contains(conclusion)) {
                            entity.setConclusion(conclusion);
                        }
                    }
                    if (aggregatedFields.get("rectifications") != null) {
                        String rect = String.valueOf(aggregatedFields.get("rectifications")).strip();
                        entity.setRectifications(rect.length() > 500 ? rect.substring(0, 500) : rect);
                    }
                }
                if ("PENDING".equals(entity.getConclusion())) {
                    entity.setConclusion("PASS");
                }
                entity.setStatus("PASS".equals(entity.getConclusion()) ? "APPROVED" : "REJECTED");
                entity.setUpdatedAt(null);
                Checks.requireUpdated(acceptanceMapper.updateById(entity));
            }

            @Override
            public void onRejected(long bizId, String operator, String comment) {
                var entity = Checks.requireFound(acceptanceMapper.selectById(bizId), "竣工验收单");
                entity.setStatus("REJECTED");
                if ("PENDING".equals(entity.getConclusion())) {
                    entity.setConclusion("RECTIFY");
                }
                entity.setUpdatedAt(null);
                Checks.requireUpdated(acceptanceMapper.updateById(entity));
            }
        };
    }
}
