package com.fundguard.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.workflow.entity.WfInstance;
import org.apache.ibatis.annotations.Select;

public interface WfInstanceMapper extends BaseMapper<WfInstance> {

    @Select("SELECT * FROM wf_instance WHERE id = #{id} FOR UPDATE")
    WfInstance lockById(long id);
}
