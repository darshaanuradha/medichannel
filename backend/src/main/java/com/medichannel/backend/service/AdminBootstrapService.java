package com.medichannel.backend.service;

import com.medichannel.backend.repository.UserRepository;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminBootstrapService {

    private static final String ADMIN_ROLE = "ADMIN";
    private static final String ADMIN_BOOTSTRAP_LOCK_SQL =
            "SELECT pg_advisory_xact_lock(1296255041, 1094995273)";

    private final JdbcTemplate jdbcTemplate;
    private final UserRepository userRepository;
    private final UserCreationService userCreationService;

    public AdminBootstrapService(
            JdbcTemplate jdbcTemplate,
            UserRepository userRepository,
            UserCreationService userCreationService) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.userCreationService = Objects.requireNonNull(userCreationService);
    }

    @Transactional
    public boolean createFirstAdmin(String email, String password) {
        jdbcTemplate.execute(ADMIN_BOOTSTRAP_LOCK_SQL);
        if (userRepository.existsByRole(ADMIN_ROLE)) {
            return false;
        }

        userCreationService.createUser(email, password, ADMIN_ROLE);
        return true;
    }
}
