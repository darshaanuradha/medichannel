package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Payment;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select payment from Payment payment where payment.appointmentId = :appointmentId")
    Optional<Payment> findByAppointmentIdForUpdate(
            @Param("appointmentId") Long appointmentId);
}
