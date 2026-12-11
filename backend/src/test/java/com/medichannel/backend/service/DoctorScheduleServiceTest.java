package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medichannel.backend.dto.DoctorSessionResponse;
import com.medichannel.backend.dto.PageResponse;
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
class DoctorScheduleServiceTest {

    private static final LocalDate DATE = LocalDate.of(2032, 5, 1);

    @Autowired
    private DoctorScheduleService schedule;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void doctorSeesOnlyOwnSessionsAndOwnAppointments() {
        long[] doctorA = createDoctor();
        long[] doctorB = createDoctor();
        long ownSession = createSession(doctorA[1]);
        long otherSession = createSession(doctorB[1]);
        addAppointments(ownSession, 3);

        PageResponse<DoctorSessionResponse> sessions =
                schedule.listSessions(doctorA[0], 0, 50);
        assertThat(sessions.content()).extracting(DoctorSessionResponse::id)
                .contains(ownSession)
                .doesNotContain(otherSession);

        assertThatThrownBy(() -> schedule.listAppointments(doctorA[0], otherSession, 0, 20))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void appointmentsArePagedInNumberOrder() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1]);
        addAppointments(session, 5);

        PageResponse<?> firstPage = schedule.listAppointments(doctor[0], session, 0, 2);
        PageResponse<?> lastPage = schedule.listAppointments(doctor[0], session, 2, 2);

        assertThat(firstPage.content()).hasSize(2);
        assertThat(firstPage.totalElements()).isEqualTo(5);
        assertThat(lastPage.content()).hasSize(1);
    }

    @Test
    void rejectsPageSizeOutsideAllowedRange() {
        long[] doctor = createDoctor();

        assertThatThrownBy(() -> schedule.listSessions(doctor[0], 0, 0))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> schedule.listSessions(doctor[0], 0, 51))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void userWithoutDoctorProfileGetsNotFound() {
        long userId = jdbc.queryForObject("""
                insert into users (email_ciphertext, email_hmac, password_hash, role)
                values (?, ?, ?, 'DOCTOR') returning id
                """, Long.class, "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");

        assertThatThrownBy(() -> schedule.listSessions(userId, 0, 20))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getReason()).isEqualTo("Doctor profile not found"));
    }

    @Test
    void inactiveDoctorLosesAccessToSchedule() {
        long[] doctor = createDoctor();
        jdbc.update("update doctors set active = false where id = ?", doctor[1]);

        assertThatThrownBy(() -> schedule.listSessions(doctor[0], 0, 20))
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

    private long createSession(long doctorId) {
        long roomId = jdbc.queryForObject(
                "insert into rooms (room_number, location) values (?, ?) returning id",
                Long.class, "R-" + UUID.randomUUID(), "Test");
        return jdbc.queryForObject("""
                insert into sessions (doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient)
                values (?, ?, ?, ?, ?, 'PHYSICAL', 10, 10) returning id
                """, Long.class,
                doctorId, roomId, DATE, LocalTime.of(9, 0), LocalTime.of(11, 0));
    }

    private void addAppointments(long sessionId, int count) {
        for (int number = 1; number <= count; number++) {
            long userId = jdbc.queryForObject("""
                    insert into users (email_ciphertext, email_hmac, password_hash, role)
                    values (?, ?, ?, 'CUSTOMER') returning id
                    """, Long.class, "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
            long patientId = jdbc.queryForObject(
                    "insert into patients (user_id, full_name_ciphertext) values (?, ?) returning id",
                    Long.class, userId, "test-ciphertext");
            jdbc.update("""
                    insert into appointments (patient_id, session_id, appointment_number,
                        booking_reference, status)
                    values (?, ?, ?, ?, 'BOOKED')
                    """, patientId, sessionId, number, "BK-" + UUID.randomUUID());
        }
    }
}
