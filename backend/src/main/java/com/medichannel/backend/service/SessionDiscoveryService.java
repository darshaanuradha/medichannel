package com.medichannel.backend.service;

import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionDiscoveryResponse;
import com.medichannel.backend.repository.SessionRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionDiscoveryService {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

    private final SessionRepository sessionRepository;
    private final Clock clock;

    @Autowired
    public SessionDiscoveryService(SessionRepository sessionRepository) {
        this(sessionRepository, Clock.systemUTC());
    }

    SessionDiscoveryService(SessionRepository sessionRepository, Clock clock) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public PageResponse<SessionDiscoveryResponse> findBookableSessions(
            Long doctorId,
            Long specialisationId,
            LocalDate sessionDate,
            String sessionType,
            int page,
            int size) {
        LocalDateTime nowInColombo = LocalDateTime.ofInstant(clock.instant(), COLOMBO);
        Page<SessionRepository.BookableSessionProjection> results =
                sessionRepository.findBookableSessions(
                        doctorId,
                        specialisationId,
                        sessionDate,
                        sessionType,
                        nowInColombo.plusHours(1),
                        nowInColombo.plusMinutes(30),
                        PageRequest.of(page, size));
        return PageResponse.from(results.map(SessionDiscoveryService::toResponse));
    }

    private static SessionDiscoveryResponse toResponse(
            SessionRepository.BookableSessionProjection session) {
        return new SessionDiscoveryResponse(
                session.getSessionId(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getSessionType(),
                session.getSessionStatus(),
                session.getMaxPatients(),
                session.getMinutesPerPatient(),
                session.getFee(),
                session.getDelayMinutes(),
                session.getAvailableAppointments(),
                session.getDoctorId(),
                session.getDoctorName(),
                session.getSpecialisationName(),
                session.getRoomId(),
                session.getRoomNumber(),
                session.getRoomLocation());
    }
}
