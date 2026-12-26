package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fundguard.domain.entity.PaymentApply;
import com.fundguard.domain.vo.PaymentApplyVO;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

public interface PaymentApplyMapper extends BaseMapper<PaymentApply> {
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    @Select("SELECT * FROM payment_apply WHERE id = #{id} FOR UPDATE")
    PaymentApply lockById(long id);

    // 等待合同行锁后要重新查库，不能复用 MyBatis 一级缓存中的空结果。
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    @Select("SELECT * FROM payment_apply WHERE idempotency_key = #{key}")
    PaymentApply byKey(String key);

    @Select("SELECT COUNT(*) FROM payment_apply WHERE active_invoice_no = #{invoice}")
    int countActiveInvoice(String invoice);

    @Select("""
            SELECT COALESCE(SUM(COALESCE(approved_amount, apply_amount)), 0.00)
            FROM payment_apply
            WHERE contract_id = #{contractId}
              AND pay_stage = 'RETENTION'
              AND status NOT IN ('REJECTED', 'WITHDRAWN')
            """)
    BigDecimal sumActiveRetention(long contractId);

    @Select("""
            SELECT COALESCE(SUM(COALESCE(approved_amount, apply_amount)), 0.00)
            FROM payment_apply WHERE contract_id = #{contractId} AND pay_stage = 'RETENTION' AND status = 'PAID'
            """)
    BigDecimal sumPaidRetention(long contractId);

    @Select("""
            SELECT a.*, c.contract_no, c.contract_name, p.project_name, u.company_name AS counterparty_name
            FROM payment_apply a
            JOIN contract_info c ON c.id = a.contract_id AND c.deleted = 0
            LEFT JOIN project_info p ON p.id = a.project_id AND p.deleted = 0
            LEFT JOIN counterparty u ON u.id = a.counterparty_id AND u.deleted = 0
            ${ew.customSqlSegment}
            """)
    List<PaymentApplyVO> views(IPage<PaymentApplyVO> page, @Param("ew") Wrapper<PaymentApply> filter);
}
