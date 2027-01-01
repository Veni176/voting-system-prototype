package votingsystem.auth;

/** No valid session cookie: missing, malformed, unknown or expired. */
public class NotLoggedInException extends RuntimeException {
    public NotLoggedInException() { super("Not logged in"); }
}
