package overskam.projectM.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import overskam.projectM.config.RateLimitProperties;
import overskam.projectM.dto.*;
import overskam.projectM.model.CustomUserDetails;
import overskam.projectM.service.AuthService;
import overskam.projectM.service.RateLimiter;
import overskam.projectM.service.SessionService;

@Slf4j
@RestController
@RequestMapping("/api/v1/auth")
@AllArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final SessionService sessionService;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties limits;
    
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@RequestBody @Valid LoginRequest loginRequest, HttpServletRequest request) {
        log.info("Logging in user...");
        // Per address and account together, so nobody can lock another user out from elsewhere
        rateLimiter.check("login", request.getRemoteAddr() + ":" + loginRequest.email(), limits.loginPerAccount());
        rateLimiter.check("login-ip", request.getRemoteAddr(), limits.loginPerIp());
        
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "User logged in successfully",
                        authService.login(loginRequest)
                )
        );
    }
    
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<Void>> register(@RequestBody @Valid RegisterRequest registerRequest, HttpServletRequest request) {
        log.info("Registering user...");
        rateLimiter.check("register", request.getRemoteAddr(), limits.registerPerIp());
        rateLimiter.check("mail", registerRequest.email(), limits.mailPerEmail());
        authService.register(registerRequest);
        return ResponseEntity.ok(new ApiResponse<>("User has been registered", null));
    }
    
    @GetMapping("/verify")
    public ResponseEntity<ApiResponse<Void>> verify(@RequestParam String token) {
        log.info("Trying to verify user's email...");
        authService.verify(token);
        
        return ResponseEntity.ok(new ApiResponse<>("User has been verified", null));
    }
    
    @PostMapping("/resend-verification")
    public ResponseEntity<ApiResponse<Void>> resendVerification(@RequestBody @Valid EmailRequest emailRequest, HttpServletRequest request) {
        log.info("User is trying to get new verification email");
        checkMailLimits(emailRequest, request);
        authService.resendVerification(emailRequest);
        
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "If the email exists and is unverified, a verification link has been sent",
                        null)
        );
    }
    
    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<Void>> requestPasswordReset(@RequestBody @Valid EmailRequest emailRequest, HttpServletRequest request) {
        log.info("User is requesting password reset");
        checkMailLimits(emailRequest, request);
        authService.requestPasswordReset(emailRequest);
        
        return ResponseEntity.ok(
                new ApiResponse<>(
                        "If an account exists for this email, a password reset link has been sent",
                        null)
        );
    }
    
    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@RequestBody @Valid PasswordResetRequest passwordResetRequest) {
        log.info("User is trying to verify password reset");
        authService.resetPassword(passwordResetRequest);
        
        return ResponseEntity.ok(new ApiResponse<>("Password changed successfully", null));
    }
    
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<LoginResponse>> refresh(@RequestBody @Valid RefreshRequest refreshRequest) {
        return ResponseEntity.ok(
                new ApiResponse<>("Session was refreshed", sessionService.refresh(refreshRequest.refreshToken()))
        );
    }
    
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@RequestBody @Valid RefreshRequest refreshRequest) {
        sessionService.close(refreshRequest.refreshToken());
        return ResponseEntity.ok(new ApiResponse<>("Logged out", null));
    }
    
    @PostMapping("/logout-all")
    public ResponseEntity<ApiResponse<Void>> logoutAll(@AuthenticationPrincipal CustomUserDetails principal) {
        sessionService.revokeAll(principal.getUser().getId());
        return ResponseEntity.ok(new ApiResponse<>("All sessions revoked", null));
    }
    
    private void checkMailLimits(EmailRequest emailRequest, HttpServletRequest request) {
        rateLimiter.check("mail-ip", request.getRemoteAddr(), limits.mailPerIp());
        rateLimiter.check("mail", emailRequest.email(), limits.mailPerEmail());
    }
}
