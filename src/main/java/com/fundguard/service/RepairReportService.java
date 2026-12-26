package com.fundguard.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.CloseRepair;
import com.fundguard.domain.dto.Requests.CreateProject;
import com.fundguard.domain.dto.Requests.CreateRepair;
import com.fundguard.domain.dto.Requests.TriageRepair;
import com.fundguard.domain.entity.RepairReport;
import com.fundguard.domain.vo.RepairReportVO;
import com.fundguard.mapper.ContractInfoMapper;
import com.fundguard.mapper.RepairReportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.List;
import java.util.Set;

import static com.fundguard.service.BusinessNumbers.Kind.REPAIR;
import static org.springframework.util.StringUtils.hasText;

@Service
@RequiredArgsConstructor
@Transactional
public class RepairReportService {
    private static final Set<String> VALID_ROUTES = Set.of("WARRANTY", "MINOR_REPAIR", "FORMAL_PROJECT");
    private final RepairReportMapper repairs;
    private final ContractInfoMapper contracts;
    private final RegistryService registry;
    private final BusinessNumbers numbers;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<RepairReportVO> list(String buildingName, String routeType, String status, String keyword) {
        var filter = Wrappers.<RepairReport>query()
                .like(hasText(buildingName), "r.building_name", buildingName)
                .eq(hasText(routeType), "r.route_type", routeType)
                .eq(hasText(status), "r.status", status)
                .and(hasText(keyword), q -> q.like("r.report_no", keyword)
                        .or().like("r.title", keyword)
                        .or().like("r.building_name", keyword)
                        .or().like("r.reporter_dept", keyword)
                        .or().like("r.description", keyword))
                .orderByDesc("r.created_at", "r.id");
        return repairs.views(filter);
    }

    public RepairReportVO create(CreateRepair request) {
        var report = new RepairReport();
        report.setReportNo(numbers.next(REPAIR));
        report.setTitle(request.title().strip());
        report.setBuildingName(request.buildingName().strip());
        report.setLocationDetail(hasText(request.locationDetail()) ? request.locationDetail().strip() : null);
        report.setReporterDept(request.reporterDept().strip());
        report.setReporterName(request.reporterName().strip());
        report.setReporterPhone(hasText(request.reporterPhone()) ? request.reporterPhone().strip() : null);
        report.setEstimatedAmount(request.estimatedAmount().setScale(2));
        report.setDescription(request.description().strip());
        report.setRouteType("PENDING_TRIAGE");
        report.setStatus("OPEN");
        repairs.insert(report);
        return view(report.getId());
    }

    public RepairReportVO triage(long id, TriageRepair request) {
        var report = Checks.requireFound(repairs.lockById(id), "修缮申报单");
        if ("CLOSED".equals(report.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "已销项的修缮申报单不能重新分流");
        }
        String routeType = request.routeType().strip();
        if (!VALID_ROUTES.contains(routeType)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "分流方式仅支持 WARRANTY、MINOR_REPAIR 或 FORMAL_PROJECT");
        }
        if (request.linkedContractId() != null) {
            Checks.requireFound(contracts.selectById(request.linkedContractId()), "关联合同");
            report.setLinkedContractId(request.linkedContractId());
        }
        if ("FORMAL_PROJECT".equals(routeType) && report.getLinkedProjectId() == null) {
            String projectName = StringUtils.hasText(request.projectName())
                    ? request.projectName().strip()
                    : report.getTitle();
            BigDecimal budgetAmount = request.budgetAmount() != null
                    ? request.budgetAmount().setScale(2)
                    : report.getEstimatedAmount();
            String managerName = StringUtils.hasText(request.managerName())
                    ? request.managerName().strip()
                    : Checks.operator(null);
            var created = registry.createProject(new CreateProject(
                    null,
                    projectName,
                    budgetAmount,
                    managerName,
                    request.fundCode(),
                    request.fundName(),
                    Year.now().getValue(),
                    StringUtils.hasText(request.fundSource()) ? request.fundSource().strip() : "FISCAL",
                    report.getBuildingName(),
                    report.getId()
            ));
            report.setLinkedProjectId(created.getId());
        }
        report.setRouteType(routeType);
        if (hasText(request.triageRemark())) {
            report.setTriageRemark(request.triageRemark().strip());
        }
        report.setStatus("IN_PROGRESS");
        report.setUpdatedAt(null);
        Checks.requireUpdated(repairs.updateById(report));
        return view(id);
    }

    public RepairReportVO close(long id, CloseRepair request) {
        var report = Checks.requireFound(repairs.lockById(id), "修缮申报单");
        if ("CLOSED".equals(report.getStatus())) {
            return view(id);
        }
        String route = report.getRouteType();
        String remark = request != null && hasText(request.closeRemark()) ? request.closeRemark().strip() : null;
        if ("PENDING_TRIAGE".equals(route)) {
            throw new BizException(ErrorCode.INVALID_STATE, "待分流修缮单不能直接销项，请先核实并完成分流");
        }
        if ("FORMAL_PROJECT".equals(route)) {
            if (report.getLinkedProjectId() == null) {
                throw new BizException(ErrorCode.INVALID_STATE, "正式立项修缮单尚未关联有效工程项目，无法销项");
            }
            Integer passedCount = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM completion_acceptance
                    WHERE status = 'APPROVED' AND conclusion = 'PASS'
                      AND (repair_id = ? OR project_id = ?)
                    """, Integer.class, id, report.getLinkedProjectId());
            if (passedCount == null || passedCount == 0) {
                throw new BizException(ErrorCode.INVALID_STATE, "正式立项修缮工程须在竣工联合验收合格（PASS）后方可销项");
            }
            jdbc.update("""
                    UPDATE completion_acceptance
                    SET hazard_closed = 1, updated_at = NOW()
                    WHERE status = 'APPROVED' AND conclusion = 'PASS'
                      AND (repair_id = ? OR project_id = ?)
                    """, id, report.getLinkedProjectId());
            report.setCloseRemark(remark != null ? remark : "竣工联合验收合格，确认销项");
        } else {
            // WARRANTY（保修返修）或 MINOR_REPAIR（零星维修）须登记完工/复验确认说明。
            if (!hasText(remark)) {
                throw new BizException(ErrorCode.INVALID_ARGUMENT, "保修返修或零星维修销项须填写完工复验确认说明");
            }
            report.setCloseRemark(remark);
        }
        report.setStatus("CLOSED");
        report.setClosedAt(LocalDateTime.now());
        report.setUpdatedAt(null);
        Checks.requireUpdated(repairs.updateById(report));
        return view(id);
    }

    private RepairReportVO view(long id) {
        return Checks.requireFound(
                repairs.views(Wrappers.<RepairReport>query().eq("r.id", id)).stream().findFirst().orElse(null),
                "修缮申报单");
    }
}
