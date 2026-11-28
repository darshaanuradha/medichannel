package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.medichannel.backend.service.AdminBootstrapService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class AdminBootstrapRunnerTest {

    private static final String ENABLED_VARIABLE =
            "MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED";
    private static final String EMAIL_VARIABLE =
            "MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL";
    private static final String PASSWORD_VARIABLE =
            "MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD";
    private static final String EMAIL = "synthetic.admin@example.invalid";
    private static final String PASSWORD = "Synthetic-Admin-Password1";

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    @Test
    void bootstrapIsDisabledWhenEnvironmentFlagIsAbsent() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);

        runWithEnvironment(service, Map.of());

        verify(service, never()).createFirstAdmin(anyString(), anyString());
    }

    @Test
    void bootstrapIsDisabledWhenEnvironmentFlagIsFalse() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);

        runWithEnvironment(service, Map.of(
                ENABLED_VARIABLE, "false",
                EMAIL_VARIABLE, EMAIL,
                PASSWORD_VARIABLE, PASSWORD));

        verify(service, never()).createFirstAdmin(anyString(), anyString());
    }

    @Test
    void explicitlyEnabledBootstrapRequiresCredentialsWithoutEchoingValues() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> runWithEnvironment(service, Map.of(ENABLED_VARIABLE, "true")));

        assertFalse(exception.getMessage().contains(PASSWORD));
        verify(service, never()).createFirstAdmin(anyString(), anyString());
    }

    @Test
    void invalidEmailConfigurationFailsWithoutEchoingCredentials() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);
        String invalidEmail = "not-an-email";

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> runWithEnvironment(service, Map.of(
                        ENABLED_VARIABLE, "true",
                        EMAIL_VARIABLE, invalidEmail,
                        PASSWORD_VARIABLE, PASSWORD)));

        assertFalse(exception.getMessage().contains(invalidEmail));
        assertFalse(exception.getMessage().contains(PASSWORD));
        verify(service, never()).createFirstAdmin(anyString(), anyString());
    }

    @Test
    void invalidEnableFlagFailsClosed() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);

        assertThrows(
                IllegalStateException.class,
                () -> runWithEnvironment(service, Map.of(ENABLED_VARIABLE, "yes")));

        verify(service, never()).createFirstAdmin(anyString(), anyString());
    }

    @Test
    void enabledBootstrapPassesCredentialsOnlyToTheServerSideService() {
        AdminBootstrapService service = mock(AdminBootstrapService.class);

        runWithEnvironment(service, Map.of(
                ENABLED_VARIABLE, "true",
                EMAIL_VARIABLE, EMAIL,
                PASSWORD_VARIABLE, PASSWORD));

        verify(service).createFirstAdmin(EMAIL, PASSWORD);
    }

    @Test
    void bootstrapDoesNotLogConfiguredCredentials(CapturedOutput output) {
        AdminBootstrapService service = mock(AdminBootstrapService.class);

        runWithEnvironment(service, Map.of(
                ENABLED_VARIABLE, "true",
                EMAIL_VARIABLE, EMAIL,
                PASSWORD_VARIABLE, PASSWORD));

        assertFalse(output.getAll().contains(EMAIL));
        assertFalse(output.getAll().contains(PASSWORD));
    }

    private static void runWithEnvironment(
            AdminBootstrapService service,
            Map<String, String> environment) {
        new AdminBootstrapRunner(service, validator).runWithEnvironment(environment);
    }
}
