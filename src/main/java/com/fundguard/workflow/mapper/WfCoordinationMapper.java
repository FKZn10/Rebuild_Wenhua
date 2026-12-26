package com.fundguard.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.workflow.entity.WfCoordination;
import org.apache.ibatis.annotations.Select;

public interface WfCoordinationMapper extends BaseMapper<WfCoordination> {

    @Select("SELECT * FROM wf_coordination WHERE id = #{id} FOR UPDATE")
    WfCoordination lockById(long id);
}
