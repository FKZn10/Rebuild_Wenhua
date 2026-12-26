package com.fundguard.service;

import com.fundguard.cache.FundCachePort;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.entity.ContractInfo;
import com.fundguard.domain.entity.ProjectInfo;
import com.fundguard.domain.entity.FundLedger;
import com.fundguard.domain.enums.LedgerBizType;
import com.fundguard.mapper.ContractInfoMapper;
import com.fundguard.mapper.FundLedgerMapper;
import com.fundguard.mapper.ProjectInfoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static com.fundguard.service.BusinessNumbers.Kind.LEDGER;

/** 只用于签约、变更生效。这两种动作均只调整可用额，不移动冻结和实付。 */
@Service
@RequiredArgsConstructor
class ContractPostingService {
    private final FundCachePort cache;
    private final ContractInfoMapper contracts;
    private final ProjectInfoMapper projects;
    private final FundLedgerMapper ledgers;
    private final BusinessNumbers numbers;

    // 所有增量都先锁同一项目。成交未转签的预留只在对应合同签约时扣除一次。
    @Transactional(propagation = Propagation.MANDATORY)
    public ProjectInfo checkBudget(long projectId, BigDecimal delta, Long convertingId) {
        var project = Checks.requireFound(projects.lockById(projectId), "项目");
        if (delta.signum() > 0) {
            var reserved = projects.reservedAmount(projectId, convertingId == null ? 0L : convertingId);
            if (project.getContractedAmount().add(reserved).add(delta).compareTo(project.getBudgetAmount()) > 0) {
                throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "已签、待转签采购和本次金额之和将超出项目预算");
            }
        }
        return project;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void post(ContractInfo contract, LedgerBizType type, String bizNo, BigDecimal delta, String operator) {
        var project = checkBudget(contract.getProjectId(), delta,
                type == LedgerBizType.CONTRACT_SIGN ? contract.getProcurementId() : null);

        contract.setUpdatedAt(null); // 交给数据库 ON UPDATE 刷新。
        Checks.requireUpdated(contracts.updateById(contract));
        project.setContractedAmount(project.getContractedAmount().add(delta));
        project.setUpdatedAt(null);
        Checks.requireUpdated(projects.updateById(project));

        var entry = new FundLedger();
        entry.setLedgerNo(numbers.next(LEDGER));
        entry.setContractId(contract.getId());
        entry.setProjectId(contract.getProjectId());
        entry.setBizType(type);
        entry.setBizNo(bizNo);
        entry.setDeltaAmount(delta);
        entry.setBeforeFrozen(contract.getFrozenAmount());
        entry.setAfterFrozen(contract.getFrozenAmount());
        entry.setBeforePaid(contract.getPaidAmount());
        entry.setAfterPaid(contract.getPaidAmount());
        entry.setBeforeAvailable(contract.availableAmount().subtract(delta));
        entry.setAfterAvailable(contract.availableAmount());
        entry.setOperator(operator);
        entry.setRemark(type.getLabel());
        ledgers.insert(entry);
        cache.invalidateAfterCommit();
    }
}
