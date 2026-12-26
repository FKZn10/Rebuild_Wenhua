package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.domain.entity.ApprovalRecord;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface ApprovalRecordMapper extends BaseMapper<ApprovalRecord> {
    /** 变更单与付款单的主键可能相同，必须同时匹配单据类型。 */
    @Select("""
            SELECT a.* FROM approval_record a
            WHERE (a.biz_type = 'CONTRACT_CHANGE' AND a.biz_id IN
                   (SELECT id FROM contract_change WHERE contract_id = #{contractId}))
               OR (a.biz_type = 'PAYMENT_APPLY' AND a.biz_id IN
                   (SELECT id FROM payment_apply WHERE contract_id = #{contractId}))
            ORDER BY a.created_at DESC, a.id DESC
            """)
    List<ApprovalRecord> forContract(long contractId);
}
