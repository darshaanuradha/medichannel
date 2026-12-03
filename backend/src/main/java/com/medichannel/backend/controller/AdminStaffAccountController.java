package com.medichannel.backend.controller;

import com.medichannel.backend.dto.CreateStaffAccountRequest;
import com.medichannel.backend.dto.CreatedStaffAccountResponse;
import com.medichannel.backend.dto.ReissuedStaffActivationCodeResponse;
import com.medichannel.backend.dto.StaffAccountPageResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.service.AdminStaffAccountService;
import com.medichannel.backend.service.RateLimitExceededException;
import com.medichannel.backend.service.RateLimitStoreUnavailableException;
import com.medichannel.backend.service.UserCreationService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/admin/staff-accounts")
public class AdminStaffAccountController {

    private final AdminStaffAccountService staffAccountService;

    public AdminStaffAccountController(AdminStaffAccountService staffAccountService) {
        this.staffAccountService = staffAccountService;
    }

    @PostMapping
    public ResponseEntity<CreatedStaffAccountResponse> create(
            @Valid @RequestBody CreateStaffAccountRequest request,
            Authentication authentication) {
        Long adminId = authenticatedAdminId(authentication);
        if (adminId == null) {
            return noStore(HttpStatus.UNAUTHORIZED, null);
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(staffAccountService.create(request, adminId));
    }

    @PostMapping("/{id}/activation-code")
    public ResponseEntity<ReissuedStaffActivationCodeResponse> reissueActivationCode(
            @PathVariable long id,
            Authentication authentication) {
        Long adminId = authenticatedAdminId(authentication);
        if (adminId == null) {
            return noStore(HttpStatus.UNAUTHORIZED, null);
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(staffAccountService.reissueActivationCode(id, adminId));
    }

    @GetMapping
    public ResponseEntity<?> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) AccountStatus status,
            Authentication authentication) {
        if (authenticatedAdminId(authentication) == null) {
            return noStore(HttpStatus.UNAUTHORIZED, null);
        }
        if (page < 0 || size < 1 || size > AdminStaffAccountService.MAX_PAGE_SIZE) {
            return error(HttpStatus.BAD_REQUEST, "Invalid pagination request");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(staffAccountService.list(page, size, status));
    }

    @ExceptionHandler(UserCreationService.DuplicateEmailException.class)
    ResponseEntity<Map<String, String>> handleDuplicateEmail() {
        return error(HttpStatus.CONFLICT, "Staff account could not be created");
    }

    @ExceptionHandler(AdminStaffAccountService.StaffActivationCodeReissueException.class)
    ResponseEntity<Map<String, String>> handleIneligibleReissue() {
        return error(HttpStatus.BAD_REQUEST, "Activation code could not be reissued");
    }

    @ExceptionHandler(RateLimitExceededException.class)
    ResponseEntity<Map<String, String>> handleRateLimitExceeded(
            RateLimitExceededException exception) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .cacheControl(CacheControl.noStore())
                .header("Retry-After", Long.toString(exception.retryAfterSeconds()))
                .body(Map.of("error", "Too many staff account requests"));
    }

    @ExceptionHandler(RateLimitStoreUnavailableException.class)
    ResponseEntity<Map<String, String>> handleRateLimitUnavailable() {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "Staff account operation is temporarily unavailable");
    }

    @ExceptionHandler({
        MethodArgumentNotValidException.class,
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<Map<String, String>> handleInvalidRequest(Exception exception) {
        return error(HttpStatus.BAD_REQUEST, "Invalid staff account request");
    }

    @ExceptionHandler(AdminStaffAccountService.InvalidStaffAccountPageRequestException.class)
    ResponseEntity<Map<String, String>> handleInvalidPageRequest() {
        return error(HttpStatus.BAD_REQUEST, "Invalid pagination request");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure() {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to process staff account request");
    }

    private static Long authenticatedAdminId(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Long adminId)
                || !authentication.getAuthorities().stream()
                        .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            return null;
        }
        return adminId > 0 ? adminId : null;
    }

    private static <T> ResponseEntity<T> noStore(HttpStatus status, T body) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(body);
    }

    private static ResponseEntity<Map<String, String>> error(
            HttpStatus status,
            String message) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", message));
    }
}
