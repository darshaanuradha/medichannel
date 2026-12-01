package com.medichannel.backend.service;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ClinicSessionRepository;
import com.medichannel.backend.repository.DoctorRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lists a doctor's own sessions and their appointments. The doctor is always
 * taken from the authenticated user id, never from the request.
 */
@Service
public class DoctorScheduleService {

    static final int MAX_PAGE_SIZE = 50;

    private final DoctorRepository doctors;
    private final ClinicSessionRepository sessions;
    private final AppointmentRepository appointments;

    public DoctorScheduleService(
            DoctorRepository doctors,
            ClinicSessionRepository sessions,
            AppointmentRepository appointments) {
        this.doctors = doctors;
        this.sessions = sessions;
        this.appointments = appointments;
    }

    @Transactional(readOnly = true)
    public PageResponse<DoctorSessionResponse> listSessions(long userId, int page, int size) {
        Pageable pageable = pageable(page, size);
        long doctorId = doctorIdFor(userId);
        return PageResponse.from(sessions
                .findByDoctorIdOrderBySessionDateAscStartTimeAscIdAsc(doctorId, pageable)
                .map(DoctorSessionResponse::from));
    }

    @Transactional(readOnly = true)
    public PageResponse<DoctorAppointmentResponse> listAppointments(
            long userId, long sessionId, int page, int size) {
        Pageable pageable = pageable(page, size);
        long doctorId = doctorIdFor(userId);
        sessions.findByIdAndDoctorId(sessionId, doctorId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Session not found"));
        return PageResponse.from(appointments
                .findBySessionIdOrderByAppointmentNumberAsc(sessionId, pageable)
                .map(DoctorAppointmentResponse::from));
    }

    private long doctorIdFor(long userId) {
        Doctor doctor = doctors.findByUserIdAndActiveTrue(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Doctor profile not found"));
        return doctor.getId();
    }

    static Pageable pageable(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid page or size");
        }
        return PageRequest.of(page, size);
    }
}
