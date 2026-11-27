package com.medichannel.backend.service;

import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.UserRepository;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationService {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailHmacService emailHmacService;
    private final String dummyPasswordHash;

    public AuthenticationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmailHmacService emailHmacService) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder);
        this.emailHmacService = Objects.requireNonNull(emailHmacService);
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional(readOnly = true)
    public Long authenticate(LoginRequest request) {
        Objects.requireNonNull(request, "Login request must not be null");

        String emailHmac = emailHmacService.computeEmailHmac(request.email());
        Optional<User> userResult = userRepository.findByEmailHmac(emailHmac);
        String passwordHash = userResult
                .map(User::getPasswordHash)
                .orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);

        if (userResult.isEmpty()) {
            throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        User user = userResult.get();
        if (!passwordMatches || !user.isActive() || user.isLocked()) {
            throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        return user.getId();
    }
}
