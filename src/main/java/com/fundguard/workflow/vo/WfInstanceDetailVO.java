package com.fundguard.workflow.vo;

import java.util.List;

public record WfInstanceDetailVO(
        WfInstanceVO instance,
        List<WfNodeVO> nodes,
        List<WfTaskVO> tasks,
        List<WfCoordinationVO> coordinations,
        List<WfCcVO> ccs
) {
}
