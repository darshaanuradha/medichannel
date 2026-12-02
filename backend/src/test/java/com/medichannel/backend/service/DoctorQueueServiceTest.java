package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.repository.ConsultationRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Transition rules for the doctor queue. Each test rolls back. */
@SpringBootTest
@Transactional
class DoctorQueueServiceTest {

    private static final LocalDate DATE = LocalDate.of(2032, 6, 1);

    @Autowired
    private DoctorQueueService queue;

    @Autowired
    private ConsultationRepository consultations;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void sessionMovesFromScheduledToInProgressToCompleted() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "scheduled");

        DoctorSessionResponse started = queue.startSession(doctor[0], session);
        assertThat(started.status()).isEqualTo("in_progress");

        DoctorSessionResponse ended = queue.endSession(doctor[0], session);
        assertThat(ended.status()).isEqualTo("completed");
    }

    @Test
    void cannotStartTwiceOrCallPatientsBeforeStart() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "scheduled");
        addAppointment(session, 1, "booked");

        assertConflict(() -> queue.callNext(doctor[0], session));
        queue.startSession(doctor[0], session);
        assertConflict(() -> queue.startSession(doctor[0], session));
    }

    @Test
    void callNextGoesInNumberOrderAndBlocksUntilCurrentIsFinished() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "in_progress");
        addAppointment(session, 1, "booked");
        addAppointment(session, 2, "booked");

        DoctorAppointmentResponse first = queue.callNext(doctor[0], session);
        assertThat(first.appointmentNumber()).isEqualTo(1);
        assertThat(first.status()).isEqualTo("in_consultation");

        assertConflict(() -> queue.callNext(doctor[0], session));

        queue.completeCurrent(doctor[0], session, first.id());
        DoctorAppointmentResponse second = queue.callNext(doctor[0], session);
        assertThat(second.appointmentNumber()).isEqualTo(2);
    }

    @Test
    void onlyTheCurrentPatientCanBeCompletedOrMarkedNoShow() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "in_progress");
        long first = addAppointment(session, 1, "booked");
        long second = addAppointment(session, 2, "booked");
        queue.callNext(doctor[0], session);

        assertConflict(() -> queue.completeCurrent(doctor[0], session, second));
        assertConflict(() -> queue.markNoShow(doctor[0], session, second));
        assertThat(queue.markNoShow(doctor[0], session, first).status()).isEqualTo("no_show");
    }

    @Test
    void arrivedPatientIsCalledAndBookedPatientCanArriveOnce() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "scheduled");
        long first = addAppointment(session, 1, "booked");
        addAppointment(session, 2, "booked");

        assertThat(queue.markArrived(doctor[0], session, first).status()).isEqualTo("arrived");
        assertConflict(() -> queue.markArrived(doctor[0], session, first));

        queue.startSession(doctor[0], session);
        assertThat(queue.callNext(doctor[0], session).id()).isEqualTo(first);
    }

    @Test
    void lateArrivalBelowTheCurrentNumberCanStillBeCalled() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "in_progress");
        long second = addAppointment(session, 2, "booked");
        addAppointment(session, 3, "booked");
        jdbc.update("update sessions set current_appointment_number = 3 where id = ?", session);

        queue.markArrived(doctor[0], session, second);
        DoctorAppointmentResponse called = queue.callNext(doctor[0], session);

        assertThat(called.id()).isEqualTo(second);
        assertThat(called.appointmentNumber()).isEqualTo(2);
    }

    @Test
    void cannotEndSessionWhilePatientIsInConsultation() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "in_progress");
        long first = addAppointment(session, 1, "booked");
        queue.callNext(doctor[0], session);

        assertConflict(() -> queue.endSession(doctor[0], session));
        queue.completeCurrent(doctor[0], session, first);
        assertThat(queue.endSession(doctor[0], session).status()).isEqualTo("completed");
    }

    @Test
    void callNextFailsWhenNobodyIsWaiting() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "in_progress");
        addAppointment(session, 1, "cancelled");

        assertConflict(() -> queue.callNext(doctor[0], session));
    }

    @Test
    void otherDoctorsAndOtherSessionsAreNotFound() {
        long[] owner = createDoctor();
        long[] intruder = createDoctor();
        long session = createSession(owner[1], "scheduled");
        long otherSession = createSession(owner[1], "in_progress");
        long foreignAppointment = addAppointment(otherSession, 1, "booked");

        assertNotFound(() -> queue.startSession(intruder[0], session));
        assertNotFound(() -> queue.callNext(intruder[0], otherSession));
        assertNotFound(() -> queue.markArrived(owner[0], session, foreignAppointment));
    }

    @Test
    void callingPatientOpensConsultationAndCompletingItClosesIt() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "in_progress");
        long appointment = addAppointment(session, 1, "booked");

        queue.callNext(doctor[0], session);
        Consultation opened = consultations.findByAppointmentId(appointment).orElseThrow();
        assertThat(opened.getStartedAt()).isNotNull();
        assertThat(opened.getEndedAt()).isNull();

        queue.completeCurrent(doctor[0], session, appointment);
        assertThat(opened.getEndedAt()).isNotNull();
    }

    private static void assertConflict(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    private static void assertNotFound(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    /** Returns {userId, doctorId}. */
    private long[] createDoctor() {
        long userId = jdbc.queryForObject("""
                insert into users (email_ciphertext, email_hmac, password_hash, role)
                values (?, ?, ?, 'DOCTOR') returning id
                """, Long.class, "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
        long specialisationId = jdbc.queryForObject(
                "insert into specialisations (name) values (?) returning id", Long.class,
                "Spec-" + UUID.randomUUID());
        long doctorId = jdbc.queryForObject("""
                insert into doctors (user_id, specialisation_id, display_name, slmc_number)
                values (?, ?, ?, ?) returning id
                """, Long.class,
                userId, specialisationId, "Test Doctor", "SLMC-" + UUID.randomUUID());
        return new long[] {userId, doctorId};
    }

    private long createSession(long doctorId, String status) {
        long roomId = jdbc.queryForObject(
                "insert into rooms (room_number, location) values (?, ?) returning id",
                Long.class, "R-" + UUID.randomUUID(), "Test");
        return jdbc.queryForObject("""
                insert into sessions (doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient, status)
                values (?, ?, ?, ?, ?, 'physical', 10, 10, ?) returning id
                """, Long.class,
                doctorId, roomId, DATE, LocalTime.of(9, 0), LocalTime.of(11, 0), status);
    }

    private long addAppointment(long sessionId, int number, String status) {
        long userId = jdbc.queryForObject("""
                insert into users (email_ciphertext, email_hmac, password_hash, role)
                values (?, ?, ?, 'CUSTOMER') returning id
                """, Long.class, "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
        long patientId = jdbc.queryForObject(
                "insert into patients (user_id, full_name_ciphertext) values (?, ?) returning id",
                Long.class, userId, "test-ciphertext");
        return jdbc.queryForObject("""
                insert into appointments (patient_id, session_id, appointment_number,
                    booking_reference, status)
                values (?, ?, ?, ?, ?) returning id
                """, Long.class, patientId, sessionId, number, "BK-" + UUID.randomUUID(), status);
    }
}
