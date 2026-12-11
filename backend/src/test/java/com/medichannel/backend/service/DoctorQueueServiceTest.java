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
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Transition rules for the doctor queue. Each test rolls back. */
@SpringBootTest
@TestPropertySource(properties = {
        "medichannel.security.email-encryption.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "medichannel.security.clinical-encryption.key=BAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQ=",
        "medichannel.security.email-hmac.key=synthetic-test-hmac-key-material-32-bytes",
        "medichannel.security.staff-activation-hmac.active-key-version=1",
        "medichannel.security.staff-activation-hmac.key-ring=1=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
        "medichannel.security.staff-display-name-encryption.active-key-version=1",
        "medichannel.security.staff-display-name-encryption.key-ring=1=AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=",
        "medichannel.security.rate-limit-scope-hmac.active-key-version=1",
        "medichannel.security.rate-limit-scope-hmac.key-ring=1=AwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwM=",
        "medichannel.security.jwt.private-key-pem=-----BEGIN PRIVATE KEY-----\\nsynthetic\\n-----END PRIVATE KEY-----",
        "medichannel.security.jwt.public-key-pem=-----BEGIN PUBLIC KEY-----\\nsynthetic\\n-----END PUBLIC KEY-----"
})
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
        long session = createSession(doctor[1], "SCHEDULED");

        DoctorSessionResponse started = queue.startSession(doctor[0], session);
        assertThat(started.status()).isEqualTo("IN_PROGRESS");

        DoctorSessionResponse ended = queue.endSession(doctor[0], session);
        assertThat(ended.status()).isEqualTo("COMPLETED");
    }

    @Test
    void cannotStartTwiceOrCallPatientsBeforeStart() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "SCHEDULED");
        addAppointment(session, 1, "BOOKED");

        assertConflict(() -> queue.callNext(doctor[0], session));
        queue.startSession(doctor[0], session);
        assertConflict(() -> queue.startSession(doctor[0], session));
    }

    @Test
    void callNextGoesInNumberOrderAndBlocksUntilCurrentIsFinished() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "IN_PROGRESS");
        addAppointment(session, 1, "ARRIVED");
        addAppointment(session, 2, "ARRIVED");

        DoctorAppointmentResponse first = queue.callNext(doctor[0], session);
        assertThat(first.appointmentNumber()).isEqualTo(1);
        assertThat(first.status()).isEqualTo("IN_CONSULTATION");

        assertConflict(() -> queue.callNext(doctor[0], session));

        queue.completeCurrent(doctor[0], session, first.id());
        DoctorAppointmentResponse second = queue.callNext(doctor[0], session);
        assertThat(second.appointmentNumber()).isEqualTo(2);
    }

    @Test
    void onlyTheCurrentPatientCanBeCompletedOrMarkedNoShow() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "IN_PROGRESS");
        long first = addAppointment(session, 1, "ARRIVED");
        long second = addAppointment(session, 2, "ARRIVED");
        queue.callNext(doctor[0], session);

        assertConflict(() -> queue.completeCurrent(doctor[0], session, second));
        assertConflict(() -> queue.markNoShow(doctor[0], session, second));
        assertThat(queue.markNoShow(doctor[0], session, first).status()).isEqualTo("NO_SHOW");
    }

    @Test
    void arrivedPatientIsCalledAndBookedPatientCanArriveOnce() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "SCHEDULED");
        long first = addAppointment(session, 1, "BOOKED");
        addAppointment(session, 2, "BOOKED");

        assertThat(queue.markArrived(doctor[0], session, first).status()).isEqualTo("ARRIVED");
        assertConflict(() -> queue.markArrived(doctor[0], session, first));

        queue.startSession(doctor[0], session);
        assertThat(queue.callNext(doctor[0], session).id()).isEqualTo(first);
    }

    @Test
    void lateArrivalBelowTheCurrentNumberCanStillBeCalled() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "IN_PROGRESS");
        long second = addAppointment(session, 2, "BOOKED");
        addAppointment(session, 3, "BOOKED");
        jdbc.update("update sessions set current_appointment_number = 3 where id = ?", session);

        queue.markArrived(doctor[0], session, second);
        DoctorAppointmentResponse called = queue.callNext(doctor[0], session);

        assertThat(called.id()).isEqualTo(second);
        assertThat(called.appointmentNumber()).isEqualTo(2);
    }

    @Test
    void cannotEndSessionWhilePatientIsInConsultation() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "IN_PROGRESS");
        long first = addAppointment(session, 1, "ARRIVED");
        queue.callNext(doctor[0], session);

        assertConflict(() -> queue.endSession(doctor[0], session));
        queue.completeCurrent(doctor[0], session, first);
        assertThat(queue.endSession(doctor[0], session).status()).isEqualTo("COMPLETED");
    }

    @Test
    void callNextFailsWhenNobodyIsWaiting() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "IN_PROGRESS");
        addAppointment(session, 1, "CANCELLED");

        assertConflict(() -> queue.callNext(doctor[0], session));
    }

    @Test
    void otherDoctorsAndOtherSessionsAreNotFound() {
        long[] owner = createDoctor();
        long[] intruder = createDoctor();
        long session = createSession(owner[1], "SCHEDULED");
        long otherSession = createSession(owner[1], "IN_PROGRESS");
        long foreignAppointment = addAppointment(otherSession, 1, "BOOKED");

        assertNotFound(() -> queue.startSession(intruder[0], session));
        assertNotFound(() -> queue.callNext(intruder[0], otherSession));
        assertNotFound(() -> queue.markArrived(owner[0], session, foreignAppointment));
    }

    @Test
    void callingPatientOpensConsultationAndCompletingItClosesIt() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "ARRIVED");

        queue.callNext(doctor[0], session);
        Consultation opened = consultations.findByAppointmentId(appointment).orElseThrow();
        assertThat(opened.getStartedAt()).isNotNull();
        assertThat(opened.getEndedAt()).isNull();

        queue.completeCurrent(doctor[0], session, appointment);
        assertThat(opened.getEndedAt()).isNotNull();
    }

    @Test
    void physicalSessionRequiresArrivedBeforeCallingAndOnlineSessionSkipsArrived() {
        long[] doctor = createDoctor();
        long physicalSession = createSession(doctor[1], "IN_PROGRESS");
        long physicalAppt = addAppointment(physicalSession, 1, "BOOKED");

        // BR-08: physical BOOKED patient cannot be called until marked ARRIVED
        assertConflict(() -> queue.callNext(doctor[0], physicalSession));
        queue.markArrived(doctor[0], physicalSession, physicalAppt);
        assertThat(queue.callNext(doctor[0], physicalSession).id()).isEqualTo(physicalAppt);

        // BR-08: online appointments skip ARRIVED and transition BOOKED -> IN_CONSULTATION
        long onlineSession = createOnlineSession(doctor[1], "IN_PROGRESS");
        long onlineAppt = addAppointment(onlineSession, 1, "BOOKED");
        assertConflict(() -> queue.markArrived(doctor[0], onlineSession, onlineAppt));
        DoctorAppointmentResponse calledOnline = queue.callNext(doctor[0], onlineSession);
        assertThat(calledOnline.id()).isEqualTo(onlineAppt);
        assertThat(calledOnline.status()).isEqualTo("IN_CONSULTATION");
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
                values (?, ?, ?, ?, ?, 'PHYSICAL', 10, 10, ?) returning id
                """, Long.class,
                doctorId, roomId, DATE, LocalTime.of(9, 0), LocalTime.of(11, 0), status);
    }

    private long createOnlineSession(long doctorId, String status) {
        return jdbc.queryForObject("""
                insert into sessions (doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient, status)
                values (?, null, ?, ?, ?, 'ONLINE', 10, 10, ?) returning id
                """, Long.class,
                doctorId, DATE, LocalTime.of(13, 0), LocalTime.of(15, 0), status);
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
