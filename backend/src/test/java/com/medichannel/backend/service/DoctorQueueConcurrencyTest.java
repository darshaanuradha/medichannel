package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

/**
 * Runs on the test database and commits its rows, so it is not wrapped in a
 * rollback transaction: the row lock must work across real connections.
 */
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
class DoctorQueueConcurrencyTest {

    private static final LocalDate DATE = LocalDate.of(2032, 7, 1);

    @Autowired
    private DoctorQueueService queue;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void simultaneousCallNextCallsGiveOneCalledPatientOnly() throws Exception {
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
                """, Long.class, userId, specialisationId, "Test Doctor", "SLMC-" + UUID.randomUUID());
        long roomId = jdbc.queryForObject(
                "insert into rooms (room_number, location) values (?, ?) returning id",
                Long.class, "R-" + UUID.randomUUID(), "Test");
        long sessionId = jdbc.queryForObject("""
                insert into sessions (doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient, status)
                values (?, ?, ?, ?, ?, 'PHYSICAL', 10, 10, 'IN_PROGRESS') returning id
                """, Long.class, doctorId, roomId, DATE, LocalTime.of(9, 0), LocalTime.of(11, 0));
        for (int number = 1; number <= 5; number++) {
            long patientUser = jdbc.queryForObject("""
                    insert into users (email_ciphertext, email_hmac, password_hash, role)
                    values (?, ?, ?, 'CUSTOMER') returning id
                    """, Long.class, "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
            long patientId = jdbc.queryForObject(
                    "insert into patients (user_id, full_name_ciphertext) values (?, ?) returning id",
                    Long.class, patientUser, "test-ciphertext");
            jdbc.update("""
                    insert into appointments (patient_id, session_id, appointment_number,
                        booking_reference, status)
                    values (?, ?, ?, ?, 'ARRIVED')
                    """, patientId, sessionId, number, "BK-" + UUID.randomUUID());
        }

        int attempts = 5;
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                futures.add(pool.submit(callNext(userId, sessionId, start)));
            }
            start.countDown();

            int successes = 0;
            int conflicts = 0;
            List<Integer> numbers = new ArrayList<>();
            for (Future<Object> future : futures) {
                Object outcome = future.get();
                if (outcome instanceof DoctorAppointmentResponse called) {
                    successes++;
                    numbers.add(called.appointmentNumber());
                } else if (outcome instanceof HttpStatus status && status == HttpStatus.CONFLICT) {
                    conflicts++;
                }
            }

            assertThat(successes).isEqualTo(1);
            assertThat(conflicts).isEqualTo(attempts - 1);
            assertThat(numbers).containsExactly(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<Object> callNext(long userId, long sessionId, CountDownLatch start) {
        return () -> {
            start.await();
            try {
                return queue.callNext(userId, sessionId);
            } catch (ResponseStatusException failure) {
                return failure.getStatusCode();
            }
        };
    }
}
