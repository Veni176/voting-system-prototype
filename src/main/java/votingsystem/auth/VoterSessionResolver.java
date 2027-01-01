package votingsystem.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.UUID;

/**
 * Lets a controller method simply declare a {@link VoterSession} parameter.
 * Spring calls this resolver, which reads the session cookie and loads the
 * session; if there is none, the request fails with 401 before the method runs.
 * So no voter endpoint can forget the login check.
 */
@Component
public class VoterSessionResolver implements HandlerMethodArgumentResolver {

    private final SessionService sessions;

    public VoterSessionResolver(SessionService sessions) {
        this.sessions = sessions;
    }

    @Override
    public boolean supportsParameter(MethodParameter p) {
        return p.getParameterType().equals(VoterSession.class);
    }

    @Override
    public VoterSession resolveArgument(MethodParameter p, ModelAndViewContainer mav,
                                        NativeWebRequest req, WebDataBinderFactory binders) {
        HttpServletRequest http = req.getNativeRequest(HttpServletRequest.class);
        if (http == null || http.getCookies() == null) throw new NotLoggedInException();
        for (Cookie c : http.getCookies()) {
            if (AuthController.SESSION_COOKIE.equals(c.getName())) {
                try {
                    return sessions.find(UUID.fromString(c.getValue())).orElseThrow(NotLoggedInException::new);
                } catch (IllegalArgumentException notAUuid) {
                    throw new NotLoggedInException();
                }
            }
        }
        throw new NotLoggedInException();
    }
}
