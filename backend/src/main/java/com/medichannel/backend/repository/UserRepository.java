package com.medichannel.backend.repository;

import com.medichannel.backend.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailHmac(String emailHmac);
}
