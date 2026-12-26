package com.fundguard.domain.vo;

import com.fundguard.domain.enums.Role;

public record AuthUserVO(String userId, String username, String displayName, Role role, String dept, String token) {}
