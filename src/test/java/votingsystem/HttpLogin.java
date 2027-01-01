package votingsystem;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Logs in over HTTP exactly like the browser pages do: challenge, sign the
 * payload with the test eID, send the signature. Works for both the voter
 * login ({@code /api/auth}) and the admin login ({@code /api/auth/admin}).
 */
public final class HttpLogin {

    private HttpLogin() { }

    /** The raw login response (status, cookies, body). */
    public static MockHttpServletResponse attempt(MockMvc http, String base, String egn, String pin) throws Exception {
        String ch = http.perform(post(base + "/challenge")).andReturn().getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
        return attemptWithPayload(http, base, egn, pin, JsonPath.read(ch, "$.nonce"), JsonPath.read(ch, "$.payload"));
    }

    /** Signs {@code payload} (which may be the wrong one, for tests) and logs in with {@code nonce}. */
    public static MockHttpServletResponse attemptWithPayload(MockMvc http, String base, String egn, String pin,
                                                             String nonce, String payload) throws Exception {
        String signed = http.perform(post("/mock-eid/sign").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nationalId\":\"%s\",\"pin\":\"%s\",\"payload\":\"%s\"}".formatted(egn, pin, payload)))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> chain = JsonPath.read(signed, "$.certificateChain");
        return http.perform(post(base + "/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"issuer":"qes","nonce":"%s","signature":"%s","certificateChain":["%s"]}"""
                    .formatted(nonce, JsonPath.<String>read(signed, "$.signature"), String.join("\",\"", chain))))
            .andReturn().getResponse();
    }

    /** Logs in and returns the session cookie; fails the test if login is refused. */
    public static Cookie cookie(MockMvc http, String base, String egn, String pin, String cookieName) throws Exception {
        MockHttpServletResponse res = attempt(http, base, egn, pin);
        if (res.getStatus() != 200) {
            throw new AssertionError("Login at " + base + " failed: " + res.getStatus() + " "
                + res.getContentAsString(StandardCharsets.UTF_8));
        }
        return res.getCookie(cookieName);
    }
}
