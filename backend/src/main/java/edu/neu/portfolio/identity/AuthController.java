package edu.neu.portfolio.identity;

import edu.neu.portfolio.http.ApiError;
import edu.neu.portfolio.http.ApiReply;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final AuthenticationManager authenticator;
    private final SessionAuthenticationStrategy sessions;
    private final SecurityContextRepository contexts;

    AuthController(AuthenticationManager authenticator, SessionAuthenticationStrategy sessions,
                   SecurityContextRepository contexts) {
        this.authenticator = authenticator;
        this.sessions = sessions;
        this.contexts = contexts;
    }

    record Csrf(String headerName, String token) {}

    record Credentials(@NotBlank @Size(max = 64) String username,
                       @NotBlank @Size(max = 256) String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    @GetMapping("/csrf")
    ApiReply<Csrf> csrf(CsrfToken token, HttpServletRequest request) {
        return ApiReply.ok(request, new Csrf(token.getHeaderName(), token.getToken()));
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> login(@Valid @RequestBody Credentials credentials,
                            HttpServletRequest request, HttpServletResponse response) {
        // The configured BCrypt encoder accepts at most 72 UTF-8 bytes.
        if (credentials.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            return ApiError.BAD_CREDENTIALS.response(request);
        }
        try {
            var result = authenticator.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                    credentials.username().trim(), credentials.password()));
            var principal = ((AccountDetails) result.getPrincipal()).current();
            var authentication = UsernamePasswordAuthenticationToken.authenticated(
                    principal, null, result.getAuthorities());
            sessions.onAuthentication(authentication, request, response);
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            contexts.saveContext(context, request, response);
            return ResponseEntity.ok(ApiReply.ok(request, principal));
        } catch (BadCredentialsException | AccountStatusException rejected) {
            return ApiError.BAD_CREDENTIALS.response(request);
        }
    }

    @GetMapping("/me")
    ApiReply<CurrentUser> me(@AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return ApiReply.ok(request, user);
    }
}
