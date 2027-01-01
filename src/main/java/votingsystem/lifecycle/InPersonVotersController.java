package votingsystem.lifecycle;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.admin.AdminPrincipal;

import java.util.List;
import java.util.UUID;

/**
 * The in-person list of a running election (behind {@code AdminAuthInterceptor}).
 *
 * <pre>
 * GET    /admin/elections/{id}/in-person            the list (masked national IDs)
 * POST   /admin/elections/{id}/in-person {nationalId}
 * DELETE /admin/elections/{id}/in-person/{entryId}  remove a wrong entry
 * </pre>
 */
@RestController
@RequestMapping("/admin/elections/{electionId}/in-person")
public class InPersonVotersController {

    private final InPersonVotersService inPerson;

    public InPersonVotersController(InPersonVotersService inPerson) {
        this.inPerson = inPerson;
    }

    public record AddRequest(String nationalId) { }

    @GetMapping
    public List<InPersonVotersService.Entry> list(@PathVariable UUID electionId) {
        return inPerson.list(electionId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InPersonVotersService.Entry add(@PathVariable UUID electionId, @RequestBody AddRequest req,
                                           @RequestAttribute(AdminPrincipal.REQUEST_ATTRIBUTE) AdminPrincipal by) {
        return inPerson.add(electionId, req.nationalId(), by);
    }

    @DeleteMapping("/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID electionId, @PathVariable long entryId) {
        inPerson.remove(electionId, entryId);
    }
}
