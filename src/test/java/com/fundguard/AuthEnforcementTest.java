package com.fundguard;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"fundguard.auth.enforce=true", "fundguard.auth.secret=" + AuthEnforcementTest.TEST_KEY})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class AuthEnforcementTest {
    static final String TEST_KEY = "integration-test-key-used-for-expiry-only";
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    @Test
    void loginIsAccessibleAndOtherRequestsRequireValidTokens() throws Exception {
        mvc.perform(get("/api/v1/payments"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));
        var response = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"finance\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn().getResponse();
        var token = json.readTree(response.getContentAsByteArray()).at("/data/token").asText();
        mvc.perform(get("/api/v1/payments").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // 使用测试密钥签署已过期的声明，确保即便签名正确也会被拒绝。
        var encoder = Base64.getUrlEncoder().withoutPadding();
        var parts = token.split("\\.");
        var claims = json.readValue(Base64.getUrlDecoder().decode(parts[1]), ObjectNode.class);
        var expired = claims.put("iat", 1).put("exp", 2);
        String content = parts[0] + "." + encoder.encodeToString(json.writeValueAsBytes(expired));
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(TEST_KEY.getBytes(UTF_8), "HmacSHA256"));
        String signed = content + "." + encoder.encodeToString(mac.doFinal(content.getBytes(UTF_8)));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + signed))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));
    }
}
