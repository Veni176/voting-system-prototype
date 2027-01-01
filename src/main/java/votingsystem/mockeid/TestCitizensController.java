package votingsystem.mockeid;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

/**
 * Test mode only, for administrators (under {@code /admin}):
 * <pre>
 * GET    /admin/test-citizens          the test citizens with cards
 * POST   /admin/test-citizens          {nationalId?, name, birthDate, districtId, pin, eligible}
 * DELETE /admin/test-citizens/{egn}    revoke the card (the register entry stays)
 * </pre>
 * Without test mode these paths don't exist (404), which is how the admin page
 * knows to hide the section.
 */
@RestController
@RequestMapping("/admin/test-citizens")
@ConditionalOnProperty(name = "voting.mock-eid.enabled", havingValue = "true")
public class TestCitizensController {

    private final TestCitizens testCitizens;

    public TestCitizensController(TestCitizens testCitizens) {
        this.testCitizens = testCitizens;
    }

    public record AddRequest(String nationalId, String name, LocalDate birthDate, String districtId, String pin,
                             Boolean eligible) { }

    @GetMapping
    public List<TestCitizens.TestCitizen> list() {
        return testCitizens.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TestCitizens.TestCitizen add(@RequestBody AddRequest req) {
        return testCitizens.add(req.nationalId(), req.name(), req.birthDate(), req.districtId(),
            req.pin() == null || req.pin().isBlank() ? DemoPopulation.PIN : req.pin().trim(),
            req.eligible() == null || req.eligible());
    }

    @DeleteMapping("/{nationalId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String nationalId) {
        if (!testCitizens.removeCard(nationalId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such test citizen");
        }
    }
}
