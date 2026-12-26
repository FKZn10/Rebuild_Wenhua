package com.fundguard.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.workflow.entity.WfTask;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface WfTaskMapper extends BaseMapper<WfTask> {

    @Select("SELECT * FROM wf_task WHERE id = #{id} FOR UPDATE")
    WfTask lockById(long id);

    @Select("""
            SELECT * FROM wf_task
            WHERE instance_id = #{instanceId}
            ORDER BY step_order ASC, id ASC
            """)
    List<WfTask> findByInstanceId(@Param("instanceId") long instanceId);

    @Select("""
            SELECT * FROM wf_task
            WHERE assignee_role = #{role}
              AND status IN ('PENDING', 'COMMUNICATING')
            ORDER BY created_at DESC, id DESC
            """)
    List<WfTask> findTodoByRole(@Param("role") String role);

    @Select("""
            SELECT * FROM wf_task
            WHERE assignee_role = #{role}
              AND status IN ('APPROVED', 'REJECTED', 'RETURNED')
            ORDER BY handled_at DESC, id DESC
            """)
    List<WfTask> findDoneByRole(@Param("role") String role);
}
