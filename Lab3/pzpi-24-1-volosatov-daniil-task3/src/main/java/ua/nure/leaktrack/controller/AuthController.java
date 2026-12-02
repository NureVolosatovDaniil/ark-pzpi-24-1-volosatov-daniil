package ua.nure.leaktrack.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;
import ua.nure.leaktrack.dto.CsrfResponse;
import ua.nure.leaktrack.dto.CurrentUserResponse;
import ua.nure.leaktrack.dto.LoginRequest;
import ua.nure.leaktrack.service.AccountService;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AccountService accounts;
    private final SecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository csrf;
    public AuthController(AccountService accounts, SecurityContextRepository contexts, HttpSessionCsrfTokenRepository csrf) {
        this.accounts = accounts;
        this.contexts = contexts;
        this.csrf = csrf;
    }

    @GetMapping("/csrf")
    public CsrfResponse csrf(@RequestAttribute("_csrf") CsrfToken token) {
        return new CsrfResponse(token.getToken(), token.getHeaderName());
    }

    @PostMapping("/login")
    public CurrentUserResponse login(@Valid @RequestBody LoginRequest request,
                                    HttpServletRequest http, HttpServletResponse response) {
        var user = accounts.authenticate(request);
        var authentication = UsernamePasswordAuthenticationToken.authenticated(user.getUserId().toString(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getUserRole())));
        new ChangeSessionIdAuthenticationStrategy().onAuthentication(authentication, http, response);
        new CsrfAuthenticationStrategy(csrf).onAuthentication(authentication, http, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, http, response);
        return accounts.me();
    }

    @GetMapping("/me")
    public CurrentUserResponse me() { return accounts.me(); }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response, SecurityContextHolder.getContext().getAuthentication());
        response.addHeader("Set-Cookie", "JSESSIONID=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax");
        return ResponseEntity.noContent().build();
    }
}