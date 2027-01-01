package votingsystem.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import votingsystem.auth.NotEligibleException;
import votingsystem.auth.NotLoggedInException;
import votingsystem.lifecycle.ElectionLifecycleService;
import votingsystem.setup.SetupExceptions;
import votingsystem.voting.VotingExceptions;
import votingsystem.identity.IdentityException;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.setup.ElectionWindow;

/**
 * Turns exceptions into HTTP answers. Login failures are deliberately vague:
 * telling an attacker "certificate revoked" vs "bad signature" vs "nonce
 * reused" helps them probe. The detailed reason goes to the server log only,
 * and the log line never contains the national ID.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public record ApiError(String error) { }

    @ExceptionHandler(IdentityException.class)
    ResponseEntity<ApiError> identity(IdentityException e) {
        log.info("Login rejected: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError("Login failed"));
    }

    /** The voter has to know why they can't vote, so the reason is shown here. */
    @ExceptionHandler(NotEligibleException.class)
    ResponseEntity<ApiError> notEligible(NotEligibleException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ApiError("Not eligible to vote: " + e.reason()));
    }

    @ExceptionHandler(ElectionWindow.NotOpen.class)
    ResponseEntity<ApiError> notOpen(ElectionWindow.NotOpen e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(e.getMessage()));
    }

    @ExceptionHandler(NotLoggedInException.class)
    ResponseEntity<ApiError> notLoggedIn(NotLoggedInException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError("Not logged in"));
    }

    @ExceptionHandler(VotingExceptions.AlreadyVoted.class)
    ResponseEntity<ApiError> alreadyVoted(VotingExceptions.AlreadyVoted e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(e.getMessage()));
    }

    @ExceptionHandler(VotingExceptions.NotYourContest.class)
    ResponseEntity<ApiError> notYourContest(VotingExceptions.NotYourContest e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ApiError(e.getMessage()));
    }

    /** Like login failures: one vague message outside, the real reason in the log. */
    @ExceptionHandler(VotingExceptions.BallotRejected.class)
    ResponseEntity<ApiError> rejected(VotingExceptions.BallotRejected e) {
        log.info("Ballot rejected: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new ApiError("Ballot rejected"));
    }

    @ExceptionHandler(VotingExceptions.RegisterChanged.class)
    ResponseEntity<ApiError> registerChanged(VotingExceptions.RegisterChanged e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ApiError("Your registration changed. Please log in again."));
    }

    @ExceptionHandler(MockEidProvider.PinException.class)
    ResponseEntity<ApiError> pin(MockEidProvider.PinException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError(e.getMessage()));
    }

    @ExceptionHandler(SetupExceptions.NotFound.class)
    ResponseEntity<ApiError> notFound(SetupExceptions.NotFound e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError(e.getMessage()));
    }

    @ExceptionHandler({SetupExceptions.SetupLocked.class, ElectionLifecycleService.InvalidState.class})
    ResponseEntity<ApiError> conflictState(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(e.getMessage()));
    }

    @ExceptionHandler(votingsystem.config.AdminAuthInterceptor.NotAdminLoggedIn.class)
    ResponseEntity<ApiError> adminNotLoggedIn(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError("Admin authentication required"));
    }

    /** Signed in correctly, but this person is not on the administrator list. */
    @ExceptionHandler(votingsystem.admin.AdminService.NotAnAdmin.class)
    ResponseEntity<ApiError> notAnAdmin(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ApiError(e.getMessage()));
    }

    @ExceptionHandler(votingsystem.admin.AdminService.AdminRuleViolation.class)
    ResponseEntity<ApiError> adminRule(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> badArg(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(e.getMessage()));
    }
}
