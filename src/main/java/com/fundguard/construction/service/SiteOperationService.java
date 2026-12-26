package com.fundguard.construction.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.construction.dto.SiteRequests.*;
import com.fundguard.construction.entity.CompletionAcceptance;
import com.fundguard.construction.entity.SiteEntryApply;
import com.fundguard.construction.entity.SitePermitApply;
import com.fundguard.construction.mapper.CompletionAcceptanceMapper;
import com.fundguard.construction.mapper.SiteEntryApplyMapper;
import com.fundguard.construction.mapper.SitePermitApplyMapper;
import com.fundguard.construction.vo.CompletionAcceptanceVO;
import com.fundguard.construction.vo.SiteEntryVO;
import com.fundguard.construction.vo.SitePermitVO;
import com.fundguard.construction.vo.SiteWorkerItem;
import com.fundguard.domain.enums.Role;
import com.fundguard.service.BusinessNumbers;
import com.fundguard.service.Checks;
import com.fundguard.workflow.port.WorkflowEnginePort;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.fundguard.service.BusinessNumbers.Kind.*;
import static org.springframework.util.StringUtils.hasText;

/**
 * 施工过程管理服务：入校审批（含身份证脱敏）、开工及动火/临水临电许可、工程竣工联合验收与隐患销项。
 * 通过 JdbcTemplate 只读补全项目/合同展示名称，不耦合合约资金域 Service。
 */
@Service
@RequiredArgsConstructor
public class SiteOperationService {

    private static final Set<String> VALID_PERMIT_TYPES = Set.of("START_WORK", "HOT_WORK", "TEMP_POWER_WATER");
    private static final TypeReference<List<SiteWorkerItem>> WORKER_LIST_TYPE = new TypeReference<>() {};

    private final SiteEntryApplyMapper entryMapper;
    private final SitePermitApplyMapper permitMapper;
    private final CompletionAcceptanceMapper acceptanceMapper;
    private final WorkflowEnginePort workflowEngine;
    private final BusinessNumbers businessNumbers;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    /* ==================== 1. 入校审批 ==================== */

    @Transactional(readOnly = true)
    public List<SiteEntryVO> entries(Long projectId, Long contractId, String status,
                                     String keyword, Long entryId, boolean unmask) {
        var list = entryMapper.selectList(Wrappers.<SiteEntryApply>lambdaQuery()
                .eq(entryId != null, SiteEntryApply::getId, entryId)
                .eq(projectId != null, SiteEntryApply::getProjectId, projectId)
                .eq(contractId != null, SiteEntryApply::getContractId, contractId)
                .eq(hasText(status), SiteEntryApply::getStatus, hasText(status) ? status.strip() : null)
                .and(hasText(keyword), q -> q.like(SiteEntryApply::getApplyNo, keyword.strip())
                        .or().like(SiteEntryApply::getContractorName, keyword.strip())
                        .or().like(SiteEntryApply::getSiteLeader, keyword.strip())
                        .or().like(SiteEntryApply::getWorkLocation, keyword.strip()))
                .orderByDesc(SiteEntryApply::getCreatedAt, SiteEntryApply::getId));

        if (list.isEmpty()) {
            return List.of();
        }
        var projectNames = loadProjectNames(list.stream().map(SiteEntryApply::getProjectId).collect(Collectors.toSet()));
        var contracts = loadContractMeta(list.stream().map(SiteEntryApply::getContractId).collect(Collectors.toSet()));
        boolean showRawIdCard = unmask && isCurrentUserAdmin();

        return list.stream()
                .map(e -> {
                    var cm = contracts.get(e.getContractId());
                    return SiteEntryVO.from(
                            e,
                            projectNames.get(e.getProjectId()),
                            cm != null ? cm.contractNo() : null,
                            parseWorkers(e.getWorkersJson(), showRawIdCard)
                    );
                })
                .toList();
    }

    @Transactional
    public SiteEntryVO createEntry(CreateSiteEntryRequest req) {
        String projectName = requireProjectName(req.projectId());
        var contractMeta = requireContractMeta(req.contractId(), req.projectId());

        String applyNo = businessNumbers.next(SITE_ENTRY);
        var currentUser = AuthContext.current();
        String initiatorId = currentUser != null ? currentUser.userId() : "1002";
        String applicant = Checks.operator("林青");
        LocalDateTime now = LocalDateTime.now();

        var entity = new SiteEntryApply();
        entity.setApplyNo(applyNo);
        entity.setProjectId(req.projectId());
        entity.setContractId(req.contractId());
        entity.setContractorName(req.contractorName().strip());
        entity.setSiteLeader(req.siteLeader().strip());
        entity.setLeaderPhone(req.leaderPhone().strip());
        entity.setWorkLocation(req.workLocation().strip());
        entity.setPlanPeriod(req.planPeriod().strip());
        entity.setWorkSummary(req.workSummary().strip());
        entity.setWorkersJson(toJson(req.workers()));
        entity.setStatus("PENDING");
        entity.setApplicant(applicant);
        entity.setCreatedAt(now);
        entryMapper.insert(entity);

        var startResult = workflowEngine.start(new WorkflowEnginePort.StartCommand(
                "WF_SITE_ENTRY",
                "SITE_ENTRY",
                entity.getId(),
                applyNo,
                "施工人员入校审批 - " + entity.getContractorName(),
                entity.getProjectId(),
                BigDecimal.ZERO,
                initiatorId,
                applicant,
                false,
                List.of()
        ));
        entity.setWfInstanceId(startResult.instanceId());
        entity.setUpdatedAt(null);
        Checks.requireUpdated(entryMapper.updateById(entity));

        return SiteEntryVO.from(entity, projectName, contractMeta.contractNo(),
                parseWorkers(entity.getWorkersJson(), false));
    }

    /* ==================== 2. 开工及动火/临水临电许可 ==================== */

    @Transactional(readOnly = true)
    public List<SitePermitVO> permits(Long projectId, String permitType, String status) {
        var list = permitMapper.selectList(Wrappers.<SitePermitApply>lambdaQuery()
                .eq(projectId != null, SitePermitApply::getProjectId, projectId)
                .eq(hasText(permitType), SitePermitApply::getPermitType,
                        hasText(permitType) ? permitType.strip().toUpperCase(Locale.ROOT) : null)
                .eq(hasText(status), SitePermitApply::getStatus, hasText(status) ? status.strip() : null)
                .orderByDesc(SitePermitApply::getCreatedAt, SitePermitApply::getId));

        if (list.isEmpty()) {
            return List.of();
        }
        var projectNames = loadProjectNames(list.stream().map(SitePermitApply::getProjectId).collect(Collectors.toSet()));
        var contracts = loadContractMeta(list.stream().map(SitePermitApply::getContractId).collect(Collectors.toSet()));

        return list.stream()
                .map(p -> {
                    var cm = contracts.get(p.getContractId());
                    return SitePermitVO.from(p, projectNames.get(p.getProjectId()),
                            cm != null ? cm.contractNo() : null);
                })
                .toList();
    }

    @Transactional
    public SitePermitVO createPermit(CreateSitePermitRequest req) {
        String permitType = req.permitType().strip().toUpperCase(Locale.ROOT);
        if (!VALID_PERMIT_TYPES.contains(permitType)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "不支持的许可类型：" + permitType);
        }
        if (req.planEnd() != null && req.planEnd().isBefore(req.planStart())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "计划结束日期不能早于计划开始日期");
        }
        String projectName = requireProjectName(req.projectId());
        var contractMeta = requireContractMeta(req.contractId(), req.projectId());

        String permitNo = businessNumbers.next(SITE_PERMIT);
        var currentUser = AuthContext.current();
        String initiatorId = currentUser != null ? currentUser.userId() : "1002";
        String applicant = Checks.operator("林青");
        LocalDateTime now = LocalDateTime.now();

        var entity = new SitePermitApply();
        entity.setPermitNo(permitNo);
        entity.setProjectId(req.projectId());
        entity.setContractId(req.contractId());
        entity.setPermitType(permitType);
        entity.setApplyUnit(req.applyUnit().strip());
        entity.setLocation(req.location().strip());
        entity.setHazardLevel(hasText(req.hazardLevel()) ? req.hazardLevel().strip() : null);
        entity.setPlanStart(req.planStart());
        entity.setPlanEnd(req.planEnd());
        entity.setLeaderName(req.leaderName().strip());
        entity.setLeaderPhone(req.leaderPhone().strip());
        entity.setContent(req.content().strip());
        entity.setStatus("PENDING");
        entity.setApplicant(applicant);
        entity.setCreatedAt(now);
        permitMapper.insert(entity);

        String titlePrefix = switch (permitType) {
            case "START_WORK" -> "开工报审许可";
            case "HOT_WORK" -> "动火作业许可";
            case "TEMP_POWER_WATER" -> "临水临电作业许可";
            default -> "施工许可";
        };
        var startResult = workflowEngine.start(new WorkflowEnginePort.StartCommand(
                "WF_SITE_PERMIT",
                "SITE_PERMIT",
                entity.getId(),
                permitNo,
                titlePrefix + " - " + entity.getLocation(),
                entity.getProjectId(),
                BigDecimal.ZERO,
                initiatorId,
                applicant,
                false,
                List.of()
        ));
        entity.setWfInstanceId(startResult.instanceId());
        entity.setUpdatedAt(null);
        Checks.requireUpdated(permitMapper.updateById(entity));

        return SitePermitVO.from(entity, projectName, contractMeta.contractNo());
    }

    /* ==================== 3. 工程竣工联合验收与隐患销项 ==================== */

    @Transactional(readOnly = true)
    public List<CompletionAcceptanceVO> acceptances(Long projectId, Long contractId, String status) {
        var list = acceptanceMapper.selectList(Wrappers.<CompletionAcceptance>lambdaQuery()
                .eq(projectId != null, CompletionAcceptance::getProjectId, projectId)
                .eq(contractId != null, CompletionAcceptance::getContractId, contractId)
                .eq(hasText(status), CompletionAcceptance::getStatus, hasText(status) ? status.strip() : null)
                .orderByDesc(CompletionAcceptance::getCreatedAt, CompletionAcceptance::getId));

        if (list.isEmpty()) {
            return List.of();
        }
        var projectNames = loadProjectNames(list.stream().map(CompletionAcceptance::getProjectId).collect(Collectors.toSet()));
        var contracts = loadContractMeta(list.stream().map(CompletionAcceptance::getContractId).collect(Collectors.toSet()));

        return list.stream()
                .map(a -> {
                    var cm = contracts.get(a.getContractId());
                    return CompletionAcceptanceVO.from(
                            a,
                            projectNames.get(a.getProjectId()),
                            cm != null ? cm.contractNo() : null,
                            cm != null ? cm.contractName() : null
                    );
                })
                .toList();
    }

    @Transactional
    public CompletionAcceptanceVO createAcceptance(CreateAcceptanceRequest req) {
        String projectName = requireProjectName(req.projectId());
        var contractMeta = requireContractMeta(req.contractId(), req.projectId());
        if (req.repairId() != null) {
            Integer cnt = jdbc.queryForObject("SELECT COUNT(*) FROM repair_report WHERE id = ? AND linked_project_id = ?",
                    Integer.class, req.repairId(), req.projectId());
            if (cnt == null || cnt == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "关联修缮申报单不存在或不属于当前项目");
            }
        }

        String acceptanceNo = businessNumbers.next(ACCEPTANCE);
        var currentUser = AuthContext.current();
        String initiatorId = currentUser != null ? currentUser.userId() : "1002";
        String applicant = Checks.operator("林青");
        LocalDateTime now = LocalDateTime.now();

        var entity = new CompletionAcceptance();
        entity.setAcceptanceNo(acceptanceNo);
        entity.setProjectId(req.projectId());
        entity.setContractId(req.contractId());
        entity.setRepairId(req.repairId());
        entity.setAcceptanceDate(req.acceptanceDate());
        entity.setScopeSummary(req.scopeSummary().strip());
        entity.setRectifications(hasText(req.rectifications()) ? req.rectifications().strip() : null);
        entity.setConclusion("PENDING");
        entity.setHazardClosed(0);
        entity.setStatus("PENDING");
        entity.setApplicant(applicant);
        entity.setCreatedAt(now);
        acceptanceMapper.insert(entity);

        var startResult = workflowEngine.start(new WorkflowEnginePort.StartCommand(
                "WF_COMPLETION_ACCEPTANCE",
                "COMPLETION_ACCEPTANCE",
                entity.getId(),
                acceptanceNo,
                "工程竣工联合验收 - " + contractMeta.contractName(),
                entity.getProjectId(),
                BigDecimal.ZERO,
                initiatorId,
                applicant,
                false,
                List.of()
        ));
        entity.setWfInstanceId(startResult.instanceId());
        entity.setUpdatedAt(null);
        Checks.requireUpdated(acceptanceMapper.updateById(entity));

        return CompletionAcceptanceVO.from(entity, projectName,
                contractMeta.contractNo(), contractMeta.contractName());
    }

    @Transactional
    public CompletionAcceptanceVO closeHazard(long id) {
        var acceptance = Checks.requireFound(acceptanceMapper.selectById(id), "竣工验收单");
        if (!"APPROVED".equals(acceptance.getStatus()) || !"PASS".equals(acceptance.getConclusion())) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅竣工验收通过后才允许执行修缮隐患销项");
        }
        acceptance.setHazardClosed(1);
        acceptance.setUpdatedAt(null);
        Checks.requireUpdated(acceptanceMapper.updateById(acceptance));

        if (acceptance.getRepairId() != null) {
            Checks.requireUpdated(jdbc.update("""
                    UPDATE repair_report
                    SET status = 'CLOSED', close_remark = COALESCE(close_remark, '竣工联合验收合格自动销项'),
                        closed_at = NOW(), updated_at = NOW()
                    WHERE id = ? AND linked_project_id = ?
                    """, acceptance.getRepairId(), acceptance.getProjectId()));
        }

        var projectNames = loadProjectNames(Set.of(acceptance.getProjectId()));
        var contracts = loadContractMeta(Set.of(acceptance.getContractId()));
        var cm = contracts.get(acceptance.getContractId());
        return CompletionAcceptanceVO.from(
                acceptance,
                projectNames.get(acceptance.getProjectId()),
                cm != null ? cm.contractNo() : null,
                cm != null ? cm.contractName() : null
        );
    }

    /* ==================== 内部辅助方法 ==================== */

    private boolean isCurrentUserAdmin() {
        var user = AuthContext.current();
        return user != null && user.token() != null && user.role() == Role.ADMIN;
    }

    private List<SiteWorkerItem> parseWorkers(String json, boolean showRawIdCard) {
        if (!hasText(json)) {
            return List.of();
        }
        try {
            List<SiteWorkerItem> raw = objectMapper.readValue(json, WORKER_LIST_TYPE);
            if (showRawIdCard) {
                return raw;
            }
            return raw.stream()
                    .map(w -> new SiteWorkerItem(
                            w.name(),
                            w.gender(),
                            maskIdCard(w.idCard()),
                            w.trade(),
                            w.phone(),
                            w.plateNo()
                    ))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法解析入校人员 JSON", e);
        }
    }

    public static String maskIdCard(String idCard) {
        if (!hasText(idCard)) {
            return idCard;
        }
        String trimmed = idCard.strip();
        if (trimmed.length() >= 10) {
            return trimmed.substring(0, 6) + "********" + trimmed.substring(trimmed.length() - 4);
        }
        if (trimmed.length() > 4) {
            return trimmed.substring(0, 2) + "****" + trimmed.substring(trimmed.length() - 2);
        }
        return "****";
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON 序列化失败", e);
        }
    }

    private String requireProjectName(long projectId) {
        var rows = jdbc.queryForList(
                "SELECT project_name FROM project_info WHERE id = ? AND deleted = 0",
                String.class, projectId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "项目不存在");
        }
        return rows.getFirst();
    }

    private ContractMeta requireContractMeta(long contractId, long expectedProjectId) {
        var rows = jdbc.query(
                "SELECT id, project_id, contract_no, contract_name FROM contract_info WHERE id = ? AND deleted = 0",
                (rs, rowNum) -> new ContractMeta(
                        rs.getLong("id"), rs.getLong("project_id"),
                        rs.getString("contract_no"), rs.getString("contract_name")),
                contractId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "合同不存在");
        }
        var meta = rows.getFirst();
        if (meta.projectId() != expectedProjectId) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "所选合同不属于当前项目");
        }
        return meta;
    }

    private Map<Long, String> loadProjectNames(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        String placeholders = ids.stream().map(id -> "?").collect(Collectors.joining(","));
        Map<Long, String> map = new HashMap<>();
        jdbc.query("SELECT id, project_name FROM project_info WHERE id IN (" + placeholders + ")",
                (RowCallbackHandler) rs -> map.put(rs.getLong("id"), rs.getString("project_name")),
                ids.toArray());
        return map;
    }

    private Map<Long, ContractMeta> loadContractMeta(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        String placeholders = ids.stream().map(id -> "?").collect(Collectors.joining(","));
        Map<Long, ContractMeta> map = new HashMap<>();
        jdbc.query("SELECT id, project_id, contract_no, contract_name FROM contract_info WHERE id IN (" + placeholders + ")",
                (RowCallbackHandler) rs -> {
                    long id = rs.getLong("id");
                    map.put(id, new ContractMeta(id, rs.getLong("project_id"),
                            rs.getString("contract_no"), rs.getString("contract_name")));
                },
                ids.toArray());
        return map;
    }

    private record ContractMeta(long id, long projectId, String contractNo, String contractName) {}
}
