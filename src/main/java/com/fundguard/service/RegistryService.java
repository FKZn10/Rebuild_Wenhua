package com.fundguard.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fundguard.cache.FundCachePort;
import com.fundguard.domain.dto.Requests.CreateCounterparty;
import com.fundguard.domain.dto.Requests.CreateProject;
import com.fundguard.domain.entity.Counterparty;
import com.fundguard.domain.entity.ProjectInfo;
import com.fundguard.domain.vo.ProjectSummaryVO;
import com.fundguard.mapper.CounterpartyMapper;
import com.fundguard.mapper.ProjectInfoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Year;

import static com.fundguard.service.BusinessNumbers.Kind.PROJECT;

@Service
@RequiredArgsConstructor
public class RegistryService {
    private final FundCachePort cache;
    private final ProjectInfoMapper projects;
    private final CounterpartyMapper parties;
    private final BusinessNumbers numbers;

    @Transactional
    public ProjectSummaryVO createProject(CreateProject request) {
        var project = new ProjectInfo();
        project.setProjectCode(numbers.suppliedOrNext(PROJECT, request.projectCode()));
        project.setProjectName(request.projectName().strip());
        project.setBudgetAmount(request.budgetAmount().setScale(2));
        project.setManagerName(request.managerName().strip());
        if (StringUtils.hasText(request.fundCode())) {
            project.setFundCode(request.fundCode().strip());
        }
        if (StringUtils.hasText(request.fundName())) {
            project.setFundName(request.fundName().strip());
        }
        project.setFundYear(request.fundYear() != null ? request.fundYear() : Year.now().getValue());
        project.setFundSource(StringUtils.hasText(request.fundSource()) ? request.fundSource().strip() : "FISCAL");
        if (StringUtils.hasText(request.buildingName())) {
            project.setBuildingName(request.buildingName().strip());
        }
        project.setRepairId(request.repairId());
        projects.insert(project);
        cache.invalidateAfterCommit();
        return projects.views(null, Wrappers.<ProjectInfo>query().eq("p.id", project.getId())).getFirst();
    }

    @Transactional
    public Counterparty createCounterparty(CreateCounterparty request) {
        var party = new Counterparty();
        party.setCompanyName(request.companyName().strip());
        party.setCreditCode(request.creditCode().strip());
        party.setPartyType(request.partyType());
        party.setBankName(request.bankName());
        party.setBankAccount(request.bankAccount());
        party.setContactName(request.contactName());
        party.setContactPhone(request.contactPhone());
        parties.insert(party);
        return parties.selectById(party.getId());
    }

    void checkReferences(Long projectId, Long partyId) {
        Checks.requireFound(projects.selectById(projectId), "项目");
        Checks.requireFound(parties.selectById(partyId), "往来单位");
    }
}
