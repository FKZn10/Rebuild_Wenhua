package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.domain.entity.RepairReport;
import com.fundguard.domain.vo.RepairReportVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface RepairReportMapper extends BaseMapper<RepairReport> {
    @Select("SELECT * FROM repair_report WHERE id = #{id} FOR UPDATE")
    RepairReport lockById(long id);

    @Select("""
            SELECT r.*
            FROM repair_report r
            ${ew.customSqlSegment}
            """)
    List<RepairReportVO> views(@Param("ew") Wrapper<RepairReport> filter);
}
