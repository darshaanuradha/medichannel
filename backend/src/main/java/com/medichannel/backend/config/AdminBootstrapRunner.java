package com.medichannel.backend.config;

import com.medichannel.backend.service.AdminBootstrapService;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import java.util.Objects;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final String ENABLED_VARIABLE =
            "MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED";
    private static final String EMAIL_VARIABLE =
            "MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL";
    private static final String PASSWORD_VARIABLE =
            "MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD";

    private final AdminBootstrapService adminBootstrapService;
    private final Validator validator;

    public AdminBootstrapRunner(
            AdminBootstrapService adminBootstrapService,
            Validator validator) {
        this.adminBootstrapService = Objects.requireNonNull(adminBootstrapService);
        this.validator = Objects.requireNonNull(validator);
    }

    @Override
    public void run(ApplicationArguments arguments) {
        runWithEnvironment(System.getenv());
    }

    void runWithEnvironment(Map<String, String> environment) {
        String enabled = environment.get(ENABLED_VARIABLE);
        if (enabled == null || enabled.isBlank() || "false".equalsIgnoreCase(enabled.trim())) {
            return;
        }
        if (!"true".equalsIgnoreCase(enabled.trim())) {
            throw new IllegalStateException(
                    ENABLED_VARIABLE + " must be set to true or false");
        }

        String email = environment.get(EMAIL_VARIABLE);
        String password = environment.get(PASSWORD_VARIABLE);
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            throw new IllegalStateException(
                    "When ADMIN bootstrap is enabled, set "
                            + EMAIL_VARIABLE + " and " + PASSWORD_VARIABLE);
        }
        if (!validator.validate(new BootstrapCredentials(email.trim(), password)).isEmpty()) {
            throw new IllegalStateException("Configured ADMIN bootstrap credentials are invalid");
        }

        adminBootstrapService.createFirstAdmin(email, password);
    }

    private record BootstrapCredentials(
            @NotBlank @Email String email,
            @NotBlank String password) {
    }
}
