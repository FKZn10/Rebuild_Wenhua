package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fundguard.domain.entity.ProjectInfo;
import com.fundguard.domain.vo.BudgetLedgerRowVO;
import com.fundguard.domain.vo.ProjectSummaryVO;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

public interface ProjectInfoMapper extends BaseMapper<ProjectInfo> {
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    @Select("SELECT * FROM project_info WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    ProjectInfo lockById(long id);

    @Select("""
            SELECT COALESCE(SUM(deal_amount), 0.00) FROM procurement_record
            WHERE project_id = #{projectId} AND status = 'COMPLETED'
              AND id <> #{convertingId}
            """)
    BigDecimal reservedAmount(long projectId, long convertingId);

    /** 单条增量更新取得项目行锁，避免并发签约互相覆盖。 */
    @Update("""
            UPDATE project_info SET contracted_amount = contracted_amount + #{delta}, version = version + 1
            WHERE id = #{id} AND deleted = 0
            """)
    int addContractedAmount(long id, BigDecimal delta);

    @Select("""
            SELECT p.id, p.project_code, p.project_name, p.budget_amount, p.contracted_amount,
                   p.paid_amount, p.manager_name, p.status,
                   p.fund_code, p.fund_name, p.fund_year, p.fund_source, p.building_name, p.repair_id,
                   p.created_at,
                   COALESCE((SELECT SUM(c.frozen_amount) FROM contract_info c
                             WHERE c.project_id = p.id AND c.status <> 'DRAFT' AND c.deleted = 0), 0.00) AS frozen_amount
            FROM project_info p
            ${ew.customSqlSegment}
            """)
    List<ProjectSummaryVO> views(IPage<ProjectSummaryVO> page, @Param("ew") Wrapper<ProjectInfo> filter);

    @Select("""
            SELECT p.id AS project_id,
                   p.project_code,
                   p.project_name,
                   p.fund_year,
                   p.fund_code,
                   p.fund_name,
                   p.fund_source,
                   p.building_name,
                   p.budget_amount,
                   p.contracted_amount,
                   COALESCE((SELECT SUM(COALESCE(pa.approved_amount, pa.apply_amount))
                             FROM payment_apply pa
                             WHERE pa.project_id = p.id AND pa.status NOT IN ('REJECTED', 'WITHDRAWN')), 0.00) AS applied_amount,
                   COALESCE((SELECT SUM(c.frozen_amount)
                             FROM contract_info c
                             WHERE c.project_id = p.id AND c.status <> 'DRAFT' AND c.deleted = 0), 0.00) AS frozen_amount,
                   p.paid_amount,
                   (p.budget_amount - p.contracted_amount -
                    COALESCE((SELECT SUM(pr.deal_amount) FROM procurement_record pr
                              WHERE pr.project_id = p.id AND pr.status = 'COMPLETED'), 0.00)) AS remaining_budget
            FROM project_info p
            ${ew.customSqlSegment}
            """)
    List<BudgetLedgerRowVO> budgetLedger(@Param("ew") Wrapper<ProjectInfo> filter);
}
