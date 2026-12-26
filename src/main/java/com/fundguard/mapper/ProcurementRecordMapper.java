package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.domain.entity.ProcurementRecord;
import com.fundguard.domain.vo.ProcurementVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface ProcurementRecordMapper extends BaseMapper<ProcurementRecord> {
    @Select("SELECT * FROM procurement_record WHERE id = #{id} FOR UPDATE")
    ProcurementRecord lockById(long id);

    @Select("""
            SELECT pr.*, p.project_name, u.company_name AS winner_name
            FROM procurement_record pr
            LEFT JOIN project_info p ON p.id = pr.project_id AND p.deleted = 0
            LEFT JOIN counterparty u ON u.id = pr.winner_counterparty_id AND u.deleted = 0
            ${ew.customSqlSegment}
            """)
    List<ProcurementVO> views(@Param("ew") Wrapper<ProcurementRecord> filter);
}
