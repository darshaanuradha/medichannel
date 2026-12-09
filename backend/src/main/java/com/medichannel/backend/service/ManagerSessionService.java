package com.medichannel.backend.service;

import com.medichannel.backend.dto.ManagerSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager service for clinic session listing and schedule operations (MN-02).
 */
@Service
public class ManagerSessionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final LocalDate UNUSED_DATE_PARAM = LocalDate.of(1970, 1, 1);
    private static final Set<String> VALID_SESSION_STATUSES =
            Set.of("OPEN", "SCHEDULED", "IN_PROGRESS", "COMPLETED", "CANCELLED");

    private final SessionRepository sessionRepository;
    private final DoctorRepository doctorRepository;
    private final SpecialisationRepository specialisationRepository;
    private final RoomRepository roomRepository;
    private final AppointmentRepository appointmentRepository;

    public ManagerSessionService(
            SessionRepository sessionRepository,
            DoctorRepository doctorRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            AppointmentRepository appointmentRepository) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.roomRepository = Objects.requireNonNull(roomRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerSessionResponse> list(
            int page,
            int size,
            LocalDate date,
            Long doctorId,
            Long roomId,
            String status) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters");
        }
        String normalizedStatus = normalizeStatusFilter(status);

        Page<Session> results = sessionRepository.findManagerSessions(
                date != null,
                date != null ? date : UNUSED_DATE_PARAM,
                doctorId != null,
                doctorId != null ? doctorId : 0L,
                roomId != null,
                roomId != null ? roomId : 0L,
                normalizedStatus != null,
                normalizedStatus != null ? normalizedStatus : "",
                PageRequest.of(page, size));

        List<Session> sessions = results.getContent();
        if (sessions.isEmpty()) {
            return PageResponse.from(results.map(ignored -> null));
        }

        Set<Long> sessionIds = sessions.stream()
                .map(Session::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> doctorIds = sessions.stream()
                .map(Session::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> roomIds = sessions.stream()
                .map(Session::getRoomId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, Doctor> doctorsById = doctorIds.isEmpty()
                ? Map.of()
                : doctorRepository.findAllById(doctorIds).stream()
                        .collect(Collectors.toMap(Doctor::getId, Function.identity()));

        Set<Long> specIds = doctorsById.values().stream()
                .map(Doctor::getSpecialisationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> specNamesById = specIds.isEmpty()
                ? Map.of()
                : specialisationRepository.findAllById(specIds).stream()
                        .collect(Collectors.toMap(Specialisation::getId, Specialisation::getName));

        Map<Long, String> roomNumbersById = roomIds.isEmpty()
                ? Map.of()
                : roomRepository.findAllById(roomIds).stream()
                        .collect(Collectors.toMap(Room::getId, Room::getRoomNumber));

        Map<Long, Long> bookedCountsBySessionId = sessionIds.isEmpty()
                ? Map.of()
                : appointmentRepository.countActiveBySessionIds(sessionIds).stream()
                        .collect(Collectors.toMap(
                                AppointmentRepository.SessionBookedCountProjection::getSessionId,
                                row -> row.getBookedCount() != null ? row.getBookedCount() : 0L));

        return PageResponse.from(results.map(session -> {
            Doctor doctor = doctorsById.get(session.getDoctorId());
            String doctorName = doctor != null ? doctor.getDisplayName() : "";
            String specName = doctor != null
                    ? specNamesById.getOrDefault(doctor.getSpecialisationId(), "")
                    : "";
            String roomNumber = session.getRoomId() != null
                    ? roomNumbersById.get(session.getRoomId())
                    : null;
            long bookedCount = bookedCountsBySessionId.getOrDefault(session.getId(), 0L);

            return new ManagerSessionResponse(
                    session.getId(),
                    session.getDoctorId(),
                    doctorName,
                    specName,
                    session.getRoomId(),
                    roomNumber,
                    session.getSessionDate(),
                    session.getStartTime(),
                    session.getEndTime(),
                    session.getSessionType(),
                    session.getMinutesPerPatient(),
                    session.getMaxPatients(),
                    session.getFee(),
                    bookedCount,
                    session.getStatus(),
                    session.getDelayMinutes());
        }));
    }

    private static String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!VALID_SESSION_STATUSES.contains(normalized)) {
            throw new InvalidRequestException(
                    "Invalid session status",
                    Map.of("status", "Invalid session status"));
        }
        return normalized;
    }
}
