package com.fundguard.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.CreateProcurement;
import com.fundguard.domain.entity.ProcurementRecord;
import com.fundguard.domain.vo.ProcurementVO;
import com.fundguard.mapper.CounterpartyMapper;
import com.fundguard.mapper.ProcurementRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static com.fundguard.service.BusinessNumbers.Kind.PROCUREMENT;
import static org.springframework.util.StringUtils.hasText;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ProcurementService {
    private static final Set<String> VALID_METHODS = Set.of(
            "OPEN_TENDER", "COMPETITIVE_NEGOTIATION", "FRAMEWORK", "DIRECT");
    private final ProcurementRecordMapper procurements;
    private final ContractPostingService posting;
    private final CounterpartyMapper parties;
    private final BusinessNumbers numbers;

    @Transactional(readOnly = true)
    public List<ProcurementVO> list(Long projectId, String procMethod, String status, String keyword) {
        var filter = Wrappers.<ProcurementRecord>query()
                .eq(projectId != null, "pr.project_id", projectId)
                .eq(hasText(procMethod), "pr.proc_method", procMethod)
                .eq(hasText(status), "pr.status", status)
                .and(hasText(keyword), q -> q.like("pr.proc_no", keyword)
                        .or().like("pr.title", keyword)
                        .or().like("pr.doc_ref", keyword)
                        .or().like("p.project_name", keyword)
                        .or().like("u.company_name", keyword))
                .orderByDesc("pr.created_at", "pr.id");
        return procurements.views(filter);
    }

    public ProcurementVO create(CreateProcurement request) {
        String method = request.procMethod().strip();
        if (!VALID_METHODS.contains(method)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "不支持的采购方式：" + method);
        }
        var project = posting.checkBudget(request.projectId(), request.dealAmount(), null);
        Checks.requireFound(parties.selectById(request.winnerCounterpartyId()), "成交单位");

        BigDecimal dealAmount = request.dealAmount().setScale(2);

        var record = new ProcurementRecord();
        record.setProcNo(numbers.next(PROCUREMENT));
        record.setProjectId(project.getId());
        record.setTitle(request.title().strip());
        record.setProcMethod(method);
        record.setWinnerCounterpartyId(request.winnerCounterpartyId());
        record.setDealAmount(dealAmount);
        record.setDealDate(request.dealDate());
        record.setDocRef(hasText(request.docRef()) ? request.docRef().strip() : null);
        record.setRemark(hasText(request.remark()) ? request.remark().strip() : null);
        record.setStatus("COMPLETED");
        record.setCreatedBy(Checks.operator(null));
        procurements.insert(record);
        return view(record.getId());
    }

    private ProcurementVO view(long id) {
        return Checks.requireFound(
                procurements.views(Wrappers.<ProcurementRecord>query().eq("pr.id", id)).stream().findFirst().orElse(null),
                "采购结果记录");
    }
}
