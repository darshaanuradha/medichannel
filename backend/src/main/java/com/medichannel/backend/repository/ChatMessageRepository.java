package com.medichannel.backend.repository;

import com.medichannel.backend.entity.ChatMessage;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /** Newest first; the service reverses the page for display. */
    List<ChatMessage> findByAppointmentIdOrderBySentAtDescIdDesc(Long appointmentId, Pageable pageable);

    List<ChatMessage> findByAppointmentIdOrderBySentAtAscIdAsc(Long appointmentId);
}
