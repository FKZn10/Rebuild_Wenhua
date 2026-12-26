package com.fundguard.construction.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 入校施工人员及车辆明细。 */
public record SiteWorkerItem(
        @NotBlank @Size(max = 64) String name,
        @NotBlank @Size(max = 16) String gender,
        @NotBlank @Size(max = 32) String idCard,
        @NotBlank @Size(max = 64) String trade,
        @NotBlank @Size(max = 32) String phone,
        @Size(max = 32) String plateNo
) {
}
