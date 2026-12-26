package com.fundguard.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.cache.FundCachePort;
import com.fundguard.common.api.PageResult;
import com.fundguard.construction.service.SiteOperationService;
import com.fundguard.domain.entity.*;
import com.fundguard.domain.enums.*;
import com.fundguard.domain.vo.*;
import com.fundguard.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.*;
import java.util.function.Function;

import static org.springframework.util.StringUtils.hasText;

/** 联表查询统一在数据库分页，详情复用同一投影并取回全部关联记录。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccountQueryService {
    private final FundCachePort cache;
    private final ProjectInfoMapper projects;
    private final CounterpartyMapper parties;
    private final ContractInfoMapper contracts;
    private final ContractChangeMapper changes;
    private final PaymentApplyMapper payments;
    private final FundLedgerMapper ledgers;
    private final ApprovalRecordMapper approvals;
    private final RepairReportMapper repairs;
    private final ProcurementRecordMapper procurements;
    private final ProjectSettlementMapper settlements;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public PageResult<ProjectSummaryVO> projects(int page, int size, String code, String name, String manager) {
        var filter = Wrappers.<ProjectInfo>query().eq("p.deleted", 0)
                .like(hasText(code), "p.project_code", code)
                .like(hasText(name), "p.project_name", name)
                .like(hasText(manager), "p.manager_name", manager)
                .orderByDesc("p.created_at", "p.id");
        if (page == 1 && (size == 20 || size == 100) && !hasText(code) && !hasText(name) && !hasText(manager)
                && TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            return cache.firstPage(size, () -> paginate(page, size, p -> projects.views(p, filter)));
        }
        return paginate(page, size, p -> projects.views(p, filter));
    }

    public ProjectSummaryVO project(long id) {
        var filter = Wrappers.<ProjectInfo>query().eq("p.deleted", 0).eq("p.id", id);
        return Checks.requireFound(projects.views(null, filter).stream().findFirst().orElse(null), "项目");
    }

    public List<BudgetLedgerRowVO> budgetLedger(Integer fundYear, String fundSource, String keyword) {
        var filter = Wrappers.<ProjectInfo>query().eq("p.deleted", 0)
                .eq(fundYear != null, "p.fund_year", fundYear)
                .eq(hasText(fundSource), "p.fund_source", fundSource)
                .and(hasText(keyword), q -> q.like("p.project_code", keyword)
                        .or().like("p.project_name", keyword)
                        .or().like("p.fund_code", keyword)
                        .or().like("p.fund_name", keyword)
                        .or().like("p.building_name", keyword))
                .orderByDesc("p.fund_year")
                .orderByAsc("p.id");
        return projects.budgetLedger(filter);
    }

    public BudgetDetailVO budgetDetails(long projectId) {
        var summaryFilter = Wrappers.<ProjectInfo>query().eq("p.deleted", 0).eq("p.id", projectId);
        var summary = Checks.requireFound(
                projects.budgetLedger(summaryFilter).stream().findFirst().orElse(null), "项目");
        var contractFilter = Wrappers.<ContractInfo>query().eq("c.deleted", 0)
                .eq("c.project_id", projectId)
                .orderByDesc("c.created_at", "c.id");
        var paymentFilter = Wrappers.<PaymentApply>query()
                .eq("a.project_id", projectId)
                .orderByDesc("a.created_at", "a.id");
        return new BudgetDetailVO(summary, contracts.views(null, contractFilter), payments.views(null, paymentFilter));
    }

    public ProjectBoardVO projectBoard(long projectId) {
        var project = project(projectId);
        var repairList = repairs.views(Wrappers.<RepairReport>query()
                .eq("r.linked_project_id", projectId)
                .orderByDesc("r.created_at", "r.id"));
        var procList = procurements.views(Wrappers.<ProcurementRecord>query()
                .eq("pr.project_id", projectId)
                .orderByDesc("pr.created_at", "pr.id"));
        var contractList = contracts.views(null, Wrappers.<ContractInfo>query()
                .eq("c.deleted", 0)
                .eq("c.project_id", projectId)
                .orderByDesc("c.created_at", "c.id"));

        Set<Long> partyIds = new LinkedHashSet<>();
        for (var c : contractList) {
            if (c.getCounterpartyId() != null) partyIds.add(c.getCounterpartyId());
        }
        for (var pr : procList) {
            if (pr.getWinnerCounterpartyId() != null) partyIds.add(pr.getWinnerCounterpartyId());
        }
        List<Counterparty> partyList = partyIds.isEmpty()
                ? List.of()
                : parties.selectList(Wrappers.<Counterparty>lambdaQuery()
                        .in(Counterparty::getId, partyIds)
                        .orderByAsc(Counterparty::getId));

        var changeList = changes.views(null, Wrappers.<ContractChange>query()
                .eq("c.project_id", projectId)
                .orderByDesc("b.created_at", "b.id"));
        var paymentList = payments.views(null, Wrappers.<PaymentApply>query()
                .eq("a.project_id", projectId)
                .orderByDesc("a.created_at", "a.id"));
        var settlementList = settlements.views(Wrappers.<ProjectSettlement>query()
                .eq("s.project_id", projectId)
                .orderByDesc("s.created_at", "s.id"));

        return new ProjectBoardVO(
                project,
                repairList,
                procList,
                partyList,
                contractList,
                changeList,
                paymentList,
                querySiteEntries(projectId),
                querySitePermits(projectId),
                queryAcceptances(projectId),
                settlementList
        );
    }

    public PageResult<Counterparty> counterparties(int page, int size, String keyword, PartyType type) {
        var filter = Wrappers.<Counterparty>lambdaQuery()
                .eq(type != null, Counterparty::getPartyType, type)
                .and(hasText(keyword), q -> q.like(Counterparty::getCompanyName, keyword)
                        .or().like(Counterparty::getCreditCode, keyword)
                        .or().like(Counterparty::getContactName, keyword))
                .orderByDesc(Counterparty::getCreatedAt, Counterparty::getId);
        return paginate(page, size, p -> parties.selectList(p, filter));
    }

    public PageResult<ContractVO> contracts(int page, int size, Long projectId, Long counterpartyId,
                                            String no, String name, ContractStatus status) {
        var filter = Wrappers.<ContractInfo>query().eq("c.deleted", 0)
                .eq(projectId != null, "c.project_id", projectId)
                .eq(counterpartyId != null, "c.counterparty_id", counterpartyId)
                .like(hasText(no), "c.contract_no", no)
                .like(hasText(name), "c.contract_name", name)
                .eq(status != null, "c.status", status)
                .orderByDesc("c.created_at", "c.id");
        return paginate(page, size, p -> contracts.views(p, filter));
    }

    public PageResult<ContractChangeVO> changes(int page, int size, Long contractId, String keyword,
                                                ChangeStatus status) {
        var filter = changeFilter(contractId)
                .eq(status != null, "b.status", status)
                .and(hasText(keyword), q -> q.like("b.change_no", keyword).or().like("b.reason", keyword)
                        .or().like("c.contract_no", keyword).or().like("c.contract_name", keyword));
        return paginate(page, size, p -> changes.views(p, filter));
    }

    public PageResult<PaymentApplyVO> payments(int page, int size, Long projectId, Long contractId,
                                               String contractNo, PayStage payStage, PaymentStatus status,
                                               String invoiceNo, String applicant) {
        var filter = Wrappers.<PaymentApply>query()
                .eq(projectId != null, "a.project_id", projectId)
                .eq(contractId != null, "a.contract_id", contractId)
                .like(hasText(contractNo), "c.contract_no", contractNo)
                .eq(payStage != null, "a.pay_stage", payStage)
                .eq(status != null, "a.status", status)
                .like(hasText(invoiceNo), "a.invoice_no", invoiceNo)
                .like(hasText(applicant), "a.applicant", applicant)
                .orderByDesc("a.created_at", "a.id");
        return paginate(page, size, p -> payments.views(p, filter));
    }

    public PaymentApplyVO payment(long id) {
        var filter = Wrappers.<PaymentApply>query().eq("a.id", id);
        return Checks.requireFound(payments.views(null, filter).stream().findFirst().orElse(null), "付款单");
    }

    public PaymentDetailVO paymentDetail(long id) {
        var filter = Wrappers.<ApprovalRecord>lambdaQuery()
                .eq(ApprovalRecord::getBizType, "PAYMENT_APPLY").eq(ApprovalRecord::getBizId, id)
                .orderByDesc(ApprovalRecord::getCreatedAt, ApprovalRecord::getId);
        return new PaymentDetailVO(payment(id), approvals.selectList(filter));
    }

    public PageResult<FundLedgerVO> ledgers(int page, int size, Long projectId, Long contractId,
                                            String contractNo, LedgerBizType type) {
        var filter = ledgerFilter(contractId)
                .eq(projectId != null, "l.project_id", projectId)
                .like(hasText(contractNo), "c.contract_no", contractNo)
                .eq(type != null, "l.biz_type", type);
        return paginate(page, size, p -> ledgers.views(p, filter));
    }

    public ContractDetailVO detail(long id) {
        return new ContractDetailVO(contract(id), changes.views(null, changeFilter(id)),
                ledgers.views(null, ledgerFilter(id)), approvals.forContract(id));
    }

    public ContractVO contract(long id) {
        var filter = Wrappers.<ContractInfo>query().eq("c.deleted", 0).eq("c.id", id);
        return Checks.requireFound(contracts.views(null, filter).stream().findFirst().orElse(null), "合同");
    }

    public ContractChangeVO change(long id) {
        var filter = Wrappers.<ContractChange>query().eq("b.id", id);
        return Checks.requireFound(changes.views(null, filter).stream().findFirst().orElse(null), "变更单");
    }

    private List<Map<String, Object>> querySiteEntries(long projectId) {
        String sql = """
                SELECT e.id, e.apply_no, e.project_id, p.project_name, e.contract_id, c.contract_no,
                       e.contractor_name, e.site_leader, e.leader_phone, e.work_location, e.plan_period,
                       e.work_summary, e.workers_json, e.status, e.wf_instance_id, e.applicant, e.created_at
                FROM site_entry_apply e
                LEFT JOIN project_info p ON p.id = e.project_id AND p.deleted = 0
                LEFT JOIN contract_info c ON c.id = e.contract_id AND c.deleted = 0
                WHERE e.project_id = ?
                ORDER BY e.created_at DESC, e.id DESC
                """;
        return jdbc.query(sql, (rs, rowNum) -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", rs.getLong("id"));
            map.put("applyNo", rs.getString("apply_no"));
            map.put("projectId", rs.getLong("project_id"));
            map.put("projectName", rs.getString("project_name"));
            map.put("contractId", rs.getLong("contract_id"));
            map.put("contractNo", rs.getString("contract_no"));
            map.put("contractorName", rs.getString("contractor_name"));
            map.put("siteLeader", rs.getString("site_leader"));
            map.put("leaderPhone", rs.getString("leader_phone"));
            map.put("workLocation", rs.getString("work_location"));
            map.put("planPeriod", rs.getString("plan_period"));
            map.put("workSummary", rs.getString("work_summary"));
            map.put("workers", parseAndMaskWorkers(rs.getString("workers_json")));
            map.put("status", rs.getString("status"));
            map.put("wfInstanceId", toLong(rs.getObject("wf_instance_id")));
            map.put("applicant", rs.getString("applicant"));
            Timestamp ts = rs.getTimestamp("created_at");
            map.put("createdAt", ts == null ? null : ts.toLocalDateTime());
            return map;
        }, projectId);
    }

    private List<Map<String, Object>> querySitePermits(long projectId) {
        String sql = """
                SELECT sp.id, sp.permit_no, sp.project_id, p.project_name, sp.contract_id, c.contract_no,
                       sp.permit_type, sp.apply_unit, sp.location, sp.hazard_level, sp.plan_start, sp.plan_end,
                       sp.leader_name, sp.leader_phone, sp.content, sp.status, sp.wf_instance_id,
                       sp.applicant, sp.created_at
                FROM site_permit_apply sp
                LEFT JOIN project_info p ON p.id = sp.project_id AND p.deleted = 0
                LEFT JOIN contract_info c ON c.id = sp.contract_id AND c.deleted = 0
                WHERE sp.project_id = ?
                ORDER BY sp.created_at DESC, sp.id DESC
                """;
        return jdbc.query(sql, (rs, rowNum) -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", rs.getLong("id"));
            map.put("permitNo", rs.getString("permit_no"));
            map.put("projectId", rs.getLong("project_id"));
            map.put("projectName", rs.getString("project_name"));
            map.put("contractId", rs.getLong("contract_id"));
            map.put("contractNo", rs.getString("contract_no"));
            map.put("permitType", rs.getString("permit_type"));
            map.put("applyUnit", rs.getString("apply_unit"));
            map.put("location", rs.getString("location"));
            map.put("hazardLevel", rs.getString("hazard_level"));
            Date start = rs.getDate("plan_start");
            Date end = rs.getDate("plan_end");
            map.put("planStart", start == null ? null : start.toLocalDate());
            map.put("planEnd", end == null ? null : end.toLocalDate());
            map.put("leaderName", rs.getString("leader_name"));
            map.put("leaderPhone", rs.getString("leader_phone"));
            map.put("content", rs.getString("content"));
            map.put("status", rs.getString("status"));
            map.put("wfInstanceId", toLong(rs.getObject("wf_instance_id")));
            map.put("applicant", rs.getString("applicant"));
            Timestamp ts = rs.getTimestamp("created_at");
            map.put("createdAt", ts == null ? null : ts.toLocalDateTime());
            return map;
        }, projectId);
    }

    private List<Map<String, Object>> queryAcceptances(long projectId) {
        String sql = """
                SELECT ca.id, ca.acceptance_no, ca.project_id, p.project_name, ca.contract_id,
                       c.contract_no, c.contract_name, ca.repair_id, ca.acceptance_date,
                       ca.scope_summary, ca.rectifications, ca.conclusion, ca.hazard_closed,
                       ca.status, ca.wf_instance_id, ca.applicant, ca.created_at
                FROM completion_acceptance ca
                LEFT JOIN project_info p ON p.id = ca.project_id AND p.deleted = 0
                LEFT JOIN contract_info c ON c.id = ca.contract_id AND c.deleted = 0
                WHERE ca.project_id = ?
                ORDER BY ca.created_at DESC, ca.id DESC
                """;
        return jdbc.query(sql, (rs, rowNum) -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", rs.getLong("id"));
            map.put("acceptanceNo", rs.getString("acceptance_no"));
            map.put("projectId", rs.getLong("project_id"));
            map.put("projectName", rs.getString("project_name"));
            map.put("contractId", rs.getLong("contract_id"));
            map.put("contractNo", rs.getString("contract_no"));
            map.put("contractName", rs.getString("contract_name"));
            map.put("repairId", toLong(rs.getObject("repair_id")));
            Date accDate = rs.getDate("acceptance_date");
            map.put("acceptanceDate", accDate == null ? null : accDate.toLocalDate());
            map.put("scopeSummary", rs.getString("scope_summary"));
            map.put("rectifications", rs.getString("rectifications"));
            map.put("conclusion", rs.getString("conclusion"));
            map.put("hazardClosed", rs.getInt("hazard_closed"));
            map.put("status", rs.getString("status"));
            map.put("wfInstanceId", toLong(rs.getObject("wf_instance_id")));
            map.put("applicant", rs.getString("applicant"));
            Timestamp ts = rs.getTimestamp("created_at");
            map.put("createdAt", ts == null ? null : ts.toLocalDateTime());
            return map;
        }, projectId);
    }

    private List<Map<String, Object>> parseAndMaskWorkers(String workersJson) {
        if (!hasText(workersJson)) {
            return List.of();
        }
        try {
            List<Map<String, Object>> list = json.readValue(workersJson, new TypeReference<>() {});
            for (var worker : list) {
                Object idCard = worker.get("idCard");
                if (idCard != null) {
                    worker.put("idCard", SiteOperationService.maskIdCard(idCard.toString()));
                }
            }
            return list;
        } catch (Exception e) {
            return List.of();
        }
    }

    private Long toLong(Object val) {
        return val instanceof Number n ? n.longValue() : null;
    }

    private QueryWrapper<ContractChange> changeFilter(Long id) {
        return Wrappers.<ContractChange>query().eq(id != null, "b.contract_id", id)
                .orderByDesc("b.created_at", "b.id");
    }

    private QueryWrapper<FundLedger> ledgerFilter(Long id) {
        return Wrappers.<FundLedger>query().eq(id != null, "l.contract_id", id)
                .orderByDesc("l.created_at", "l.id");
    }

    private <T> PageResult<T> paginate(int page, int size, Function<Page<T>, List<T>> query) {
        var request = new Page<T>(page, size);
        var rows = query.apply(request);
        return new PageResult<>(rows, request.getTotal());
    }
}
