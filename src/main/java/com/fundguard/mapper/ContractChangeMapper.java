package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fundguard.domain.entity.ContractChange;
import com.fundguard.domain.vo.ContractChangeVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface ContractChangeMapper extends BaseMapper<ContractChange> {
    @Select("SELECT * FROM contract_change WHERE id = #{id} FOR UPDATE")
    ContractChange lockById(long id);

    @Select("""
            SELECT b.*, c.contract_no, c.contract_name
            FROM contract_change b JOIN contract_info c ON c.id = b.contract_id AND c.deleted = 0
            ${ew.customSqlSegment}
            """)
    List<ContractChangeVO> views(IPage<ContractChangeVO> page, @Param("ew") Wrapper<ContractChange> filter);
}
