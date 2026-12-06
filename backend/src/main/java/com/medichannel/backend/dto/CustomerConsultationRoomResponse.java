package com.medichannel.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerConsultationRoomResponse(
        Long appointmentId,
        String bookingReference,
        String doctorName,
        String specialisationName,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        String sessionType,
        String appointmentStatus,
        String roomStatus,
        boolean canJoin,
        boolean canSendMessages,
        OffsetDateTime startedAt,
        OffsetDateTime endedAt,
        List<ConsultationChatMessageResponse> messages) {
}
