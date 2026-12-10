package com.medichannel.backend.service;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.SessionRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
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
    private final SessionRepository sessions;
    private final AppointmentRepository appointments;
    private final PatientRepository patients;
    private final PersonalDataEncryptionService personalDataEncryptionService;

    @Autowired
    public DoctorScheduleService(
            DoctorRepository doctors,
            SessionRepository sessions,
            AppointmentRepository appointments,
            PatientRepository patients,
            PersonalDataEncryptionService personalDataEncryptionService) {
        this.doctors = doctors;
        this.sessions = sessions;
        this.appointments = appointments;
        this.patients = patients;
        this.personalDataEncryptionService = personalDataEncryptionService;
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
        Page<Appointment> appointmentPage = appointments
                .findBySessionIdOrderByAppointmentNumberAsc(sessionId, pageable);

        Map<Long, String> patientNames = resolvePatientNames(appointmentPage);
        return PageResponse.from(appointmentPage.map(appointment ->
                DoctorAppointmentResponse.from(
                        appointment,
                        patientNames.get(appointment.getPatientId()))));
    }

    long doctorIdFor(long userId) {
        Doctor doctor = doctors.findByUserIdAndActiveTrue(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Doctor profile not found"));
        return doctor.getId();
    }

    private Map<Long, String> resolvePatientNames(Page<Appointment> page) {
        Set<Long> patientIds = page.getContent().stream()
                .map(Appointment::getPatientId)
                .collect(Collectors.toSet());
        if (patientIds.isEmpty() || patients == null || personalDataEncryptionService == null) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        for (Patient patient : patients.findAllById(patientIds)) {
            result.put(patient.getId(), decryptNameSafely(patient));
        }
        return result;
    }

    private String decryptNameSafely(Patient patient) {
        String cipher = patient.getFullNameCiphertext();
        if (cipher == null || cipher.isBlank()) {
            return "Patient #" + patient.getId();
        }
        try {
            return personalDataEncryptionService.decrypt(cipher);
        } catch (IllegalArgumentException | IllegalStateException failure) {
            return "Patient #" + patient.getId();
        }
    }

    static Pageable pageable(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid page or size");
        }
        return PageRequest.of(page, size);
    }
}
