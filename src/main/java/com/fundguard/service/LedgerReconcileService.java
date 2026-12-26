package com.fundguard.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fundguard.domain.entity.ContractInfo;
import com.fundguard.domain.entity.FundLedger;
import com.fundguard.domain.entity.ProjectInfo;
import com.fundguard.domain.enums.ContractStatus;
import com.fundguard.domain.enums.LedgerBizType;
import com.fundguard.domain.vo.LedgerReconcileVO;
import com.fundguard.mapper.ContractInfoMapper;
import com.fundguard.mapper.FundLedgerMapper;
import com.fundguard.mapper.ProjectInfoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.math.BigDecimal.ZERO;

@Service
@RequiredArgsConstructor
public class LedgerReconcileService {
    private final FundLedgerMapper ledgers;
    private final ContractInfoMapper contracts;
    private final ProjectInfoMapper projects;

    /** 一个快照内读取流水、合同和项目，避免中途签约造成误报。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LedgerReconcileVO reconcile() {
        List<String> issues = new ArrayList<>();
        Map<Long, Balance> closing = new HashMap<>();
        Map<Long, Totals> totals = new HashMap<>();
        var signed = contracts.selectList(Wrappers.<ContractInfo>lambdaQuery()
                .ne(ContractInfo::getStatus, ContractStatus.DRAFT).orderByAsc(ContractInfo::getId));
        Map<Long, Long> projectIds = new HashMap<>();
        for (var contract : signed) {
            projectIds.put(contract.getId(), contract.getProjectId());
            totals.merge(contract.getProjectId(),
                    new Totals(contract.getCurrentAmount(), contract.getPaidAmount()), Totals::plus);
        }

        // 同合同的流水在行锁保护下按插入顺序串行生成，应用与数据库时钟精度不一致时仍按主键回放。
        var order = Wrappers.<FundLedger>lambdaQuery()
                .orderByAsc(FundLedger::getContractId, FundLedger::getId);
        // 逐行处理，只保留每份合同的最近一笔期末余额。
        int[] count = {0};
        ledgers.selectList(order, context -> {
            var entry = context.getResultObject();
            count[0]++;
            if (!entry.getProjectId().equals(projectIds.get(entry.getContractId()))) {
                issues.add(entry.getLedgerNo() + " 未匹配到同项目的非草稿合同");
            }
            replay(entry, closing, issues);
        });

        for (var contract : signed) {
            var last = closing.get(contract.getId());
            if (last == null) {
                issues.add(contract.getContractNo() + " 缺少资金流水");
            } else if (!last.matches(contract.getFrozenAmount(), contract.getPaidAmount(), contract.availableAmount())) {
                issues.add(contract.getContractNo() + " 流水期末与合同的冻结、实付或可用额不符");
            }
        }
        for (var project : projects.selectList(Wrappers.<ProjectInfo>lambdaQuery().orderByAsc(ProjectInfo::getId))) {
            var sum = totals.getOrDefault(project.getId(), new Totals(ZERO, ZERO));
            totals.remove(project.getId());
            if (project.getContractedAmount().compareTo(sum.contracted()) != 0) {
                issues.add(project.getProjectCode() + " 已签额不符，应为 " + sum.contracted());
            }
            if (sum.contracted().compareTo(project.getBudgetAmount()) > 0) {
                issues.add(project.getProjectCode() + " 合同总额超过项目预算");
            }
            if (project.getPaidAmount().compareTo(sum.paid()) != 0) {
                issues.add(project.getProjectCode() + " 实付额不符，应为 " + sum.paid());
            }
        }
        totals.keySet().forEach(id -> issues.add("非草稿合同关联的项目不存在，项目 ID " + id));
        return new LedgerReconcileVO(issues.isEmpty(), count[0], signed.size(), issues);
    }

    private void replay(FundLedger entry, Map<Long, Balance> closing, List<String> issues) {
        var previous = closing.put(entry.getContractId(),
                new Balance(entry.getAfterFrozen(), entry.getAfterPaid(), entry.getAfterAvailable()));
        if ((previous == null) != (entry.getBizType() == LedgerBizType.CONTRACT_SIGN)) {
            issues.add(entry.getLedgerNo() + " 签约流水缺失或重复");
        }
        var opening = previous == null ? new Balance(ZERO, ZERO, ZERO) : previous;
        if (!opening.matches(entry.getBeforeFrozen(), entry.getBeforePaid(), entry.getBeforeAvailable())) {
            issues.add(entry.getLedgerNo() + " 期初余额与上笔期末不衔接");
        }
        var expected = opening.apply(entry.getBizType(), entry.getDeltaAmount());
        if (!expected.matches(entry.getAfterFrozen(), entry.getAfterPaid(), entry.getAfterAvailable())
                || (entry.getBizType() == LedgerBizType.PAY_APPROVE && entry.getDeltaAmount().signum() != 0)) {
            issues.add(entry.getLedgerNo() + " 资金动作与期末余额不符");
        }
    }

    private record Balance(BigDecimal frozen, BigDecimal paid, BigDecimal available) {
        boolean matches(BigDecimal frozen, BigDecimal paid, BigDecimal available) {
            return this.frozen.compareTo(frozen) == 0 && this.paid.compareTo(paid) == 0
                    && this.available.compareTo(available) == 0;
        }

        Balance apply(LedgerBizType type, BigDecimal delta) {
            return switch (type) {
                case CONTRACT_SIGN, CHANGE_APPROVE -> new Balance(frozen, paid, available.add(delta));
                case PAY_FREEZE -> new Balance(frozen.add(delta), paid, available.subtract(delta));
                case PAY_UNFREEZE -> new Balance(frozen.subtract(delta), paid, available.add(delta));
                case PAY_APPROVE -> this;
                case PAY_SETTLE -> new Balance(frozen.subtract(delta), paid.add(delta), available);
            };
        }
    }

    private record Totals(BigDecimal contracted, BigDecimal paid) {
        Totals plus(Totals other) {
            return new Totals(contracted.add(other.contracted), paid.add(other.paid));
        }
    }
}
