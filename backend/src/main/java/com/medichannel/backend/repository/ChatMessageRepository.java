package com.medichannel.backend.repository;

import com.medichannel.backend.entity.ChatMessage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByAppointmentIdOrderBySentAtAscIdAsc(Long appointmentId);
}
