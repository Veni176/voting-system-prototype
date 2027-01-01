package votingsystem.tally;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.crypto.ElGamalCiphertext;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.crypto.VerifiableShuffle;

import java.util.List;
import java.util.UUID;

/**
 * Trustee endpoints for uploading verifiable shuffle stages and threshold
 * decryption shares, plus simulated helpers for prototype demonstrations.
 */
@RestController
@RequestMapping("/trustee")
public class TrusteeController {

    private final TallyService tally;
    private final SimulatedTrusteeStore simulated;

    public TrusteeController(TallyService tally, SimulatedTrusteeStore simulated) {
        this.tally = tally;
        this.simulated = simulated;
    }

    public record MixStageRequest(int stageNo, String trustee, List<String> outputsJson, String proofJson) { }
    public record SimulateMixRequest(String trustee) { }
    public record DecryptionShareRequest(String proofJson) { }

    @PostMapping("/{contestId}/mix-stage")
    public TallyService.MixStageResult submitMixStage(@PathVariable UUID contestId,
                                                      @RequestBody MixStageRequest req) {
        List<ElGamalCiphertext> outputs = req.outputsJson().stream()
            .map(ElGamalCiphertext::fromJson)
            .toList();
        VerifiableShuffle.ShuffleProof proof = VerifiableShuffle.ShuffleProof.fromJson(req.proofJson());
        return tally.submitMixStage(contestId, req.stageNo(), req.trustee(), outputs, proof);
    }

    @PostMapping("/{contestId}/simulate-mix")
    public TallyService.MixStageResult simulateMix(@PathVariable UUID contestId,
                                                   @RequestBody SimulateMixRequest req) {
        return tally.runTrusteeShuffle(contestId, req.trustee());
    }

    @PostMapping("/{contestId}/decryption-share")
    public TallyService.DecryptionShareResult submitDecryptionShare(@PathVariable UUID contestId,
                                                                    @RequestBody DecryptionShareRequest req) {
        var proof = ShamirSecretSharing.DecryptionShareProof.fromJson(req.proofJson());
        return tally.submitDecryptionShare(contestId, proof);
    }

    @PostMapping("/{contestId}/simulate-tally")
    public TallyService.PublishResult simulateTally(@PathVariable UUID contestId) {
        return simulated.simulateFullTally(contestId);
    }
}
