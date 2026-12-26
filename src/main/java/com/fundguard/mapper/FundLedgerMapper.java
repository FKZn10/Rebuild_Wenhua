package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fundguard.domain.entity.FundLedger;
import com.fundguard.domain.vo.FundLedgerVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface FundLedgerMapper extends BaseMapper<FundLedger> {
    @Select("""
            SELECT l.*, c.contract_no, c.contract_name
            FROM fund_ledger l LEFT JOIN contract_info c ON c.id = l.contract_id
            ${ew.customSqlSegment}
            """)
    List<FundLedgerVO> views(IPage<FundLedgerVO> page, @Param("ew") Wrapper<FundLedger> filter);
}
