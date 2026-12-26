package com.fundguard.common.auth;

import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.vo.AuthUserVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Arrays;

@Component
public class AuthInterceptor implements HandlerInterceptor {
    private final JwtTokenService tokens;
    private final boolean enforce;

    public AuthInterceptor(JwtTokenService tokens, @Value("${fundguard.auth.enforce:true}") boolean enforce) {
        this.tokens = tokens;
        this.enforce = enforce;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var headers = request.getHeaders("Authorization");
        AuthUserVO user;
        if (headers.hasMoreElements()) {
            String header = headers.nextElement();
            if (headers.hasMoreElements() || !header.startsWith("Bearer ")) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            user = tokens.verify(header.substring(7));
        } else {
            var path = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            if (enforce && !"/api/v1/auth/login".equals(path) && !"/api/v1/health".equals(path)) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            user = tokens.demoAdmin();
        }
        if (handler instanceof HandlerMethod method) {
            var roles = method.getMethodAnnotation(AllowedRoles.class);
            if (roles != null && !Arrays.asList(roles.value()).contains(user.role())) {
                throw new BizException(ErrorCode.FORBIDDEN);
            }
        }
        // preHandle 抛异常时不会调用当前拦截器的 afterCompletion，因此最后再写入。
        AuthContext.set(user);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        AuthContext.clear();
    }
}
