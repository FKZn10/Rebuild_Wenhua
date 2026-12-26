package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.domain.entity.ProjectSettlement;
import com.fundguard.domain.vo.ProjectSettlementVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface ProjectSettlementMapper extends BaseMapper<ProjectSettlement> {
    @Select("SELECT * FROM project_settlement WHERE id = #{id} FOR UPDATE")
    ProjectSettlement lockById(long id);

    @Select("""
            SELECT s.*, p.project_name, c.contract_no, c.contract_name
            FROM project_settlement s
            LEFT JOIN project_info p ON p.id = s.project_id AND p.deleted = 0
            LEFT JOIN contract_info c ON c.id = s.contract_id AND c.deleted = 0
            ${ew.customSqlSegment}
            """)
    List<ProjectSettlementVO> views(@Param("ew") Wrapper<ProjectSettlement> filter);
}
