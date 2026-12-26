package com.fundguard.service;

import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 服务端统一会签策略：正式登录环境下强制走多部门会签，禁止客户端通过参数或直批接口绕过审批。
 * 仅在显式关闭认证/会签强制开关的历史兼容测试中保留旧直批通道。
 */
@Component
public class WorkflowPolicy {
    private final boolean enforce;

    public WorkflowPolicy(@Value("${fundguard.workflow.enforce:true}") boolean enforce) {
        this.enforce = enforce;
    }

    public boolean enforced() {
        return enforce && !AuthContext.anonymousDemo();
    }

    public boolean shouldStartWorkflow(Boolean requested, boolean defaultIfUnenforced) {
        if (enforced()) {
            return true;
        }
        return requested != null ? requested : defaultIfUnenforced;
    }

    public void requireDirectAllowed(Long wfInstanceId) {
        if (wfInstanceId != null) {
            throw new BizException(ErrorCode.INVALID_STATE, "该单据已关联会签，请通过待办中心办理");
        }
        if (enforced()) {
            throw new BizException(ErrorCode.INVALID_STATE, "正式业务单据须通过多部门会签流程办理，禁止绕过会签直批");
        }
    }
}
