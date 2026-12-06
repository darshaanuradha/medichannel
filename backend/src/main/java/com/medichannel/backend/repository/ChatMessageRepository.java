package com.medichannel.backend.repository;

import com.medichannel.backend.entity.ChatMessage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("""
            SELECT m FROM ChatMessage m
            JOIN FETCH m.sender s
            WHERE m.appointment.id = :appointmentId
            ORDER BY m.sentAt ASC, m.id ASC
            """)
    List<ChatMessage> findByAppointmentIdOrderBySentAtAsc(@Param("appointmentId") Long appointmentId);
}
