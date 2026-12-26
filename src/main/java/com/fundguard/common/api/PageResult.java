package com.fundguard.common.api;

import java.util.List;

/** rows 仅包含当前页，total 为符合查询条件的全部记录数。 */
public record PageResult<T>(List<T> rows, long total) {

    public PageResult {
        rows = List.copyOf(rows);
    }
}
