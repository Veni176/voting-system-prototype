package votingsystem.mockeid;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.cert.CertificateEncodingException;
import java.util.Base64;
import java.util.List;

/**
 * HTTP face of the fake eID, so the browser can "use its card".
 * In a real deployment this controller doesn't exist: the provider's app or
 * card reader does the signing on the voter's side.
 *
 * <pre>
 * POST /mock-eid/enroll {nationalId, name, pin}  - in-person issuance stand-in
 * POST /mock-eid/sign   {nationalId, pin, payload} -> {signature, certificateChain}
 * POST /mock-eid/revoke {nationalId}             - report a lost card
 * </pre>
 */
@RestController
@RequestMapping("/mock-eid")
@ConditionalOnProperty(name = "voting.mock-eid.enabled", havingValue = "true")
public class MockEidController {

    private final MockEidProvider eid;

    public MockEidController(MockEidProvider eid) {
        this.eid = eid;
    }

    public record EnrollRequest(String nationalId, String name, String pin) { }
    /** {@code payload} is the text from /api/auth/challenge, signed as UTF-8 bytes. */
    public record SignRequest(String nationalId, String pin, String payload) { }
    public record SignResponse(String signature, List<String> certificateChain) { }
    public record RevokeRequest(String nationalId) { }

    @PostMapping("/enroll")
    @ResponseStatus(HttpStatus.CREATED)
    public void enroll(@RequestBody EnrollRequest req) {
        eid.enroll("PNOBG-" + req.nationalId(), req.name(), req.pin(), true);
    }

    @PostMapping("/sign")
    public SignResponse sign(@RequestBody SignRequest req) throws CertificateEncodingException {
        MockEidProvider.SignResult r = eid.sign(req.nationalId(), req.pin(),
            req.payload().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Base64.Encoder b64 = Base64.getEncoder();
        List<String> chain = new java.util.ArrayList<>();
        for (var c : r.chain()) chain.add(b64.encodeToString(c.getEncoded()));
        return new SignResponse(b64.encodeToString(r.signature()), chain);
    }

    @PostMapping("/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@RequestBody RevokeRequest req) {
        eid.revoke(req.nationalId());
    }
}
