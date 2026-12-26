package com.fundguard.common.auth;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.enums.Role;
import com.fundguard.domain.vo.AuthUserVO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;

@Service
public class JwtTokenService {
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final String HEADER = encode("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(UTF_8));
    private static final Map<String, Account> ACCOUNTS = new LinkedHashMap<>();

    static {
        ACCOUNTS.put("admin", new Account("1001", "周明（基建与后勤处）", Role.ADMIN, "基建与后勤处"));
        ACCOUNTS.put("operator", new Account("1002", "林青（合同经办）", Role.OPERATOR, "基建科"));
        ACCOUNTS.put("audit", new Account("1004", "陈默（审计法务处）", Role.AUDIT, "审计法务处"));
        ACCOUNTS.put("finance", new Account("1003", "唐静（计划财务处）", Role.FINANCE, "计划财务处"));
        ACCOUNTS.put("leader", new Account("1005", "王振华（分管校领导）", Role.LEADER, "校领导办公室"));
    }

    private final ObjectMapper json;
    private final SecretKeySpec key;

    public JwtTokenService(ObjectMapper json, @Value("${fundguard.auth.secret:}") String secret) {
        this.json = json;
        // 本地未指定密钥时每次启动随机生成，避免把固定签名密钥写进源码。
        byte[] bytes = secret.isBlank() ? new SecureRandom().generateSeed(32) : secret.getBytes(UTF_8);
        if (bytes.length < 32) throw new IllegalArgumentException("JWT 密钥至少需要 32 字节");
        key = new SecretKeySpec(bytes, "HmacSHA256");
    }

    public List<AuthUserVO> listAccounts() {
        return ACCOUNTS.entrySet().stream()
                .map(e -> e.getValue().user(e.getKey(), null))
                .toList();
    }

    public AuthUserVO findByRole(Role role) {
        return ACCOUNTS.entrySet().stream()
                .filter(e -> e.getValue().role() == role)
                .findFirst()
                .map(e -> e.getValue().user(e.getKey(), null))
                .orElse(demoAdmin());
    }

    public AuthUserVO login(String username, String password) {
        if (username == null || !ACCOUNTS.containsKey(username) || !"password123".equals(password)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        var account = ACCOUNTS.get(username);
        long now = Instant.now().getEpochSecond();
        var claims = Map.of("sub", username, "userId", account.id(), "role", account.role(),
                "iat", now, "exp", now + 7200);
        try {
            String content = HEADER + "." + encode(json.writeValueAsBytes(claims));
            return account.user(username, content + "." + sign(content));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法生成登录凭证", e);
        }
    }

    public AuthUserVO verify(String token) {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || !HEADER.equals(parts[0])
                || !MessageDigest.isEqual(sign(parts[0] + "." + parts[1]).getBytes(UTF_8), parts[2].getBytes(UTF_8))) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        try {
            var claims = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
            String username = claims.path("sub").asText();
            var account = ACCOUNTS.get(username);
            if (account == null || claims.path("exp").asLong() <= Instant.now().getEpochSecond()
                    || !account.id().equals(claims.path("userId").asText())
                    || !account.role().name().equals(claims.path("role").asText())) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            return account.user(username, token);
        } catch (IOException | IllegalArgumentException e) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }

    AuthUserVO demoAdmin() {
        return ACCOUNTS.get("admin").user("admin", null);
    }

    private String sign(String content) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return encode(mac.doFinal(content.getBytes(UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("无法执行 JWT 签名", e);
        }
    }

    private static String encode(byte[] bytes) {
        return ENCODER.encodeToString(bytes);
    }

    private record Account(String id, String displayName, Role role, String dept) {
        AuthUserVO user(String username, String token) {
            return new AuthUserVO(id, username, displayName, role, dept, token);
        }
    }
}
