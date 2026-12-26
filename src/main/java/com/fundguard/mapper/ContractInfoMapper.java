package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fundguard.domain.entity.ContractInfo;
import com.fundguard.domain.vo.ContractVO;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface ContractInfoMapper extends BaseMapper<ContractInfo> {
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    @Select("SELECT * FROM contract_info WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    ContractInfo lockById(long id);

    @Select("""
            SELECT c.*, p.project_code, p.project_name, u.company_name AS counterparty_name,
                   w.status AS workflow_status,
                   c.retention_amount - COALESCE((SELECT SUM(COALESCE(a.approved_amount, a.apply_amount))
                       FROM payment_apply a WHERE a.contract_id = c.id AND a.pay_stage = 'RETENTION'
                       AND a.status NOT IN ('REJECTED', 'WITHDRAWN')), 0) AS remaining_retention
            FROM contract_info c
            LEFT JOIN wf_instance w ON w.id = c.wf_instance_id
            LEFT JOIN project_info p ON p.id = c.project_id AND p.deleted = 0
            LEFT JOIN counterparty u ON u.id = c.counterparty_id AND u.deleted = 0
            ${ew.customSqlSegment}
            """)
    List<ContractVO> views(IPage<ContractVO> page, @Param("ew") Wrapper<ContractInfo> filter);
}
