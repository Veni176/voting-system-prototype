package votingsystem.admin;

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

import java.util.List;

/** Admins manage the admin list (behind {@code AdminAuthInterceptor}). */
@RestController
@RequestMapping("/admin/administrators")
public class AdministratorsController {

    private final AdminService admins;

    public AdministratorsController(AdminService admins) {
        this.admins = admins;
    }

    public record AddRequest(String nationalId, String name) { }

    @GetMapping
    public List<AdminService.AdminView> list() {
        return admins.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminService.AdminView add(@RequestBody AddRequest req,
                                      @RequestAttribute(AdminPrincipal.REQUEST_ATTRIBUTE) AdminPrincipal by) {
        return admins.add(req.nationalId(), req.name(), by);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable long id,
                       @RequestAttribute(AdminPrincipal.REQUEST_ATTRIBUTE) AdminPrincipal by) {
        admins.remove(id, by);
    }
}
