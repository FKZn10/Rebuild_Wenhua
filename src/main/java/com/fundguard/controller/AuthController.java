package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.auth.JwtTokenService;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.Login;
import com.fundguard.domain.vo.AuthUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    private final JwtTokenService tokens;

    @PostMapping("/login")
    public CommonResponse<AuthUserVO> login(@RequestBody Login request) {
        return CommonResponse.ok(tokens.login(request.username(), request.password()));
    }

    @GetMapping("/me")
    public CommonResponse<AuthUserVO> me() {
        var user = AuthContext.current();
        if (user.token() == null) throw new BizException(ErrorCode.UNAUTHORIZED);
        return CommonResponse.ok(user);
    }

    @GetMapping("/accounts")
    public CommonResponse<List<AuthUserVO>> accounts() {
        return CommonResponse.ok(tokens.listAccounts());
    }
}
