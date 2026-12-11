package com.medichannel.backend.controller;

import com.medichannel.backend.dto.AdminAccountPageResponse;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.dto.AdminCreateAccountRequest;
import com.medichannel.backend.dto.AdminPasswordResetResponse;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.security.JwtAuthenticationDetails;
import com.medichannel.backend.service.AdminAccountService;
import com.medichannel.backend.service.StaffPasswordService;
import com.medichannel.backend.service.UserCreationService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * ADMIN account administration (proposed — pending TL-01 approval of paths, fields and status codes).
 * AD-01: POST create staff account. AD-02: GET list, POST activate/deactivate.
 * AD-03: POST {id}/reset-password returns a one-time temporary password (DOCTOR/MANAGER only).
 * ADMIN-only access is enforced in SecurityConfig. Error bodies are generic and never
 * echo submitted values.
 */
@RestController
@RequestMapping("/api/v1/admin/accounts")
public class AdminAccountController {

    private static final String INVALID_REQUEST_MESSAGE = "Invalid account request";
    private static final String CONFLICT_MESSAGE = "Account could not be created";
    private static final String NOT_FOUND_MESSAGE = "Account not found";
    private static final String STATUS_CONFLICT_MESSAGE = "Account status could not be changed";
    private static final String RESET_CONFLICT_MESSAGE = "Password could not be reset for this account";
    private static final String UNEXPECTED_MESSAGE = "Account request failed";

    private final AdminAccountService adminAccountService;
    private final StaffPasswordService staffPasswordService;

    public AdminAccountController(
            AdminAccountService adminAccountService,
            StaffPasswordService staffPasswordService) {
        this.adminAccountService = adminAccountService;
        this.staffPasswordService = staffPasswordService;
    }

    // ---- AD-01 ----

    @PostMapping
    public ResponseEntity<AdminAccountResponse> createStaffAccount(
            @Valid @RequestBody AdminCreateAccountRequest request, Authentication authentication) {
        AdminAccountResponse response = request.displayName() == null
                ? adminAccountService.createStaffAccount(
                        actingAdminId(authentication),
                        request.email(), request.password(), request.role())
                : adminAccountService.createStaffAccount(
                        actingAdminId(authentication),
                        request.email(), request.password(), request.role(), request.displayName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Cache-Control", "no-store")
                .body(response);
    }

    // ---- AD-02 ----

    @GetMapping
    public ResponseEntity<AdminAccountPageResponse> listAccounts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String search) {
        AdminAccountPageResponse body = (search == null || search.isBlank())
                ? adminAccountService.listAccounts(page, size, role, active)
                : adminAccountService.listAccounts(page, size, role, active, search);
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(body);
    }

    @PostMapping("/{userId}/activate")
    public ResponseEntity<AdminAccountResponse> activate(
            @PathVariable Long userId, Authentication authentication) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(adminAccountService.setAccountActive(actingAdminId(authentication), userId, true));
    }

    @PostMapping("/{userId}/deactivate")
    public ResponseEntity<AdminAccountResponse> deactivate(
            @PathVariable Long userId, Authentication authentication) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(adminAccountService.setAccountActive(actingAdminId(authentication), userId, false));
    }

    @PostMapping("/{userId}/unlock")
    public ResponseEntity<AdminAccountResponse> unlock(
            @PathVariable Long userId, Authentication authentication) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(adminAccountService.unlockAccount(actingAdminId(authentication), userId));
    }

    // ---- AD-03 ----

    @PostMapping("/{userId}/reset-password")
    public ResponseEntity<AdminPasswordResetResponse> resetPassword(
            @PathVariable Long userId, Authentication authentication) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(staffPasswordService.resetStaffPassword(actingAdminId(authentication), userId));
    }

    private static Long actingAdminId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof Long userId)
                || !(authentication.getDetails() instanceof JwtAuthenticationDetails)) {
            throw new IllegalStateException("Authenticated ADMIN principal is required");
        }
        return userId;
    }

    // ---- Error mapping ----

    @ExceptionHandler({
        AdminAccountService.InvalidStaffRoleException.class,
        AdminAccountService.InvalidAccountQueryException.class,
        PasswordComplexityException.class,
        IllegalArgumentException.class,
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<Map<String, String>> handleInvalidRequest() {
        return ResponseEntity.badRequest().body(Map.of("error", INVALID_REQUEST_MESSAGE));
    }

    @ExceptionHandler({
        UserCreationService.DuplicateEmailException.class,
        UserCreationService.UserCreationException.class
    })
    ResponseEntity<Map<String, String>> handleConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", CONFLICT_MESSAGE));
    }

    @ExceptionHandler(AdminAccountService.AccountNotFoundException.class)
    ResponseEntity<Map<String, String>> handleNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", NOT_FOUND_MESSAGE));
    }

    @ExceptionHandler(AdminAccountService.AccountStatusChangeNotAllowedException.class)
    ResponseEntity<Map<String, String>> handleStatusConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", STATUS_CONFLICT_MESSAGE));
    }

    @ExceptionHandler(StaffPasswordService.PasswordResetNotAllowedException.class)
    ResponseEntity<Map<String, String>> handleResetConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", RESET_CONFLICT_MESSAGE));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpected() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", UNEXPECTED_MESSAGE));
    }
}
