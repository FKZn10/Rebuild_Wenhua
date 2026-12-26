package com.fundguard.service;

import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.SubmitPayment;
import com.fundguard.domain.vo.PaymentApplyVO;
import com.fundguard.lock.DistributedLockPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentSubmissionGuard {
    private final DistributedLockPort locks;
    private final PaymentApplyService payments;

    // 在事务代理外等待，避免重放请求占用数据库连接，提交或回滚完成后才释放。
    public PaymentApplyVO submit(SubmitPayment request) {
        String key = "lock:payment:idem:" + request.idempotencyKey().strip();
        String token = UUID.randomUUID().toString();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!locks.tryLock(key, token, 10_000)) {
            if (System.nanoTime() - deadline >= 0) {
                throw new BizException(ErrorCode.DUPLICATE_KEY, "同一付款申请正在处理，请稍后使用原幂等键重试");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BizException(ErrorCode.DUPLICATE_KEY, "等待付款申请处理被中断，请稍后重试");
            }
        }
        try {
            return payments.submit(request);
        } finally {
            try {
                locks.unlock(key, token);
            } catch (DataAccessException e) {
                log.warn("付款防重锁释放失败，等待租约到期", e);
            }
        }
    }
}
