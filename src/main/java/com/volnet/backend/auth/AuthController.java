package com.volnet.backend.auth;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService service;

    record Login(@Email @NotBlank String email, @NotBlank String password) {}

    record Refresh(@NotBlank String refreshToken) {}

    record EmailInput(@Email @NotBlank String email) {}

    record Password(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 10, max = 72) String password) {}

    record Reset(@NotBlank String token, @NotBlank @Size(min = 10, max = 72) String password) {}

    record Profile(@NotBlank @Size(max = 120) String displayName) {}

    @PostMapping("/auth/register")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    Api<Long> register(@Valid @RequestBody AuthService.Registration body) {
        return ok(service.register(body, false));
    }

    @PostMapping("/auth/login")
    Api<AuthService.Tokens> login(@Valid @RequestBody Login body) {
        return ok(service.login(body.email, body.password));
    }

    @PostMapping("/auth/refresh")
    Api<AuthService.Tokens> refresh(@Valid @RequestBody Refresh body) {
        return ok(service.rotate(body.refreshToken));
    }

    @PostMapping("/auth/logout")
    Api<Boolean> logout() {
        service.logout();
        return ok(true);
    }

    @PostMapping("/auth/forgot-password")
    Api<Boolean> forgot(@Valid @RequestBody EmailInput body) {
        service.forgot(body.email);
        return ok(true);
    }

    @PostMapping("/auth/reset-password")
    Api<Boolean> reset(@Valid @RequestBody Reset body) {
        service.reset(body.token, body.password);
        return ok(true);
    }

    @PatchMapping("/auth/change-password")
    Api<Boolean> change(@Valid @RequestBody Password body) {
        service.change(body.currentPassword, body.password);
        return ok(true);
    }

    @GetMapping("/me")
    Api<com.volnet.backend.user.AccountMapper.Self> me() {
        return ok(service.profile(null));
    }

    @PatchMapping("/me")
    Api<com.volnet.backend.user.AccountMapper.Self> update(@Valid @RequestBody Profile body) {
        return ok(service.profile(body.displayName));
    }

    @PostMapping("/me/deactivate")
    Api<Boolean> deactivate() {
        service.enabled(false);
        return ok(true);
    }
}
