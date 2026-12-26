package com.fundguard.service;

import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigInteger;
import java.time.Year;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** 业务号独立于自增主键。编号包含逻辑删除的历史行，最终由唯一键防止并发重号。 */
@Component
@RequiredArgsConstructor
public class BusinessNumbers {
    private final JdbcTemplate jdbc;

    @RequiredArgsConstructor
    public enum Kind {
        PROJECT("XM", "project_info", "project_code", false),
        CONTRACT("HT", "contract_info", "contract_no", false),
        CHANGE("BG", "contract_change", "change_no", false),
        PAYMENT("FK", "payment_apply", "apply_no", true),
        VOUCHER("PZ", "payment_apply", "voucher_no", true),
        LEDGER("LS", "fund_ledger", "ledger_no", true),
        REPAIR("BX", "repair_report", "report_no", true),
        PROCUREMENT("CG", "procurement_record", "proc_no", true),
        SITE_ENTRY("RX", "site_entry_apply", "apply_no", true),
        SITE_PERMIT("XK", "site_permit_apply", "permit_no", true),
        ACCEPTANCE("YS", "completion_acceptance", "acceptance_no", true),
        SETTLEMENT("JS", "project_settlement", "settlement_no", true),
        WORKFLOW("LC", "wf_instance", "instance_no", true);

        private final String prefix;
        private final String table;
        private final String column;
        private final boolean guarded;
    }

    public String suppliedOrNext(Kind kind, String supplied) {
        return StringUtils.hasText(supplied) ? supplied.strip() : next(kind);
    }

    public String next(Kind kind) {
        String period = kind == Kind.VOUCHER
                ? YearMonth.now().format(DateTimeFormatter.ofPattern("yyyyMM")) : Year.now().toString();
        String prefix = kind.prefix + "-" + period + "-";
        // 发号行锁持有到外层事务结束。首次发号、切换年月或允许手填时核对历史最大号。
        String previous = kind.guarded ? jdbc.queryForObject(
                "SELECT last_no FROM business_sequence WHERE kind = ? FOR UPDATE", String.class, kind.prefix) : null;
        BigInteger last = previous != null && previous.startsWith(prefix)
                ? new BigInteger(previous.substring(prefix.length())) : BigInteger.ZERO;
        if (last.signum() == 0 || kind == Kind.VOUCHER) last = last.max(latestSuffix(kind, prefix));
        String number = prefix + String.format(Locale.ROOT, "%03d", last.add(BigInteger.ONE));
        if (number.length() > 32) {
            throw new BizException(ErrorCode.DATA_CONSTRAINT, "业务编号已超出字段长度");
        }
        if (kind.guarded) {
            Checks.requireUpdated(jdbc.update("UPDATE business_sequence SET last_no = ? WHERE kind = ?",
                    number, kind.prefix));
        }
        return number;
    }

    private BigInteger latestSuffix(Kind kind, String prefix) {
        String sql = """
                SELECT %1$s FROM %2$s WHERE %1$s REGEXP ?
                ORDER BY CHAR_LENGTH(%1$s) DESC, %1$s DESC LIMIT 1
                """.formatted(kind.column, kind.table);
        var latest = jdbc.queryForList(sql, String.class, "^" + prefix + "([0-9]{3}|[1-9][0-9]{3,})$");
        return latest.isEmpty() ? BigInteger.ZERO
                : new BigInteger(latest.getFirst().substring(prefix.length()));
    }
}
