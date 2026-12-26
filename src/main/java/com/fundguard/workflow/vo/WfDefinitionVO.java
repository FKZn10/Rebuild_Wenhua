package com.fundguard.workflow.vo;

import com.fundguard.workflow.entity.WfDefinition;

import java.util.List;

public record WfDefinitionVO(
        Long id,
        String code,
        String name,
        String bizType,
        Integer version,
        Integer active,
        String description,
        List<WfNodeVO> nodes
) {
    public static WfDefinitionVO from(WfDefinition def, List<WfNodeVO> nodes) {
        return new WfDefinitionVO(
                def.getId(),
                def.getCode(),
                def.getName(),
                def.getBizType(),
                def.getVersion(),
                def.getActive(),
                def.getDescription(),
                nodes
        );
    }
}
