package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.medichannel.backend.dto.CustomerDashboardResponse;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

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
class CustomerDashboardIntegrationTest {

    @Autowired
    private CustomerDashboardService dashboardService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void loadsAndSerializesDashboardWithAppointmentAndNotification() throws Exception {
        String tag = UUID.randomUUID().toString();
        Long customerUserId = jdbc.queryForObject(
                """
                INSERT INTO public.users (email_ciphertext, email_hmac, password_hash, role, account_status)
                VALUES (?, ?, 'not-a-real-hash', 'CUSTOMER', 'ACTIVE')
                RETURNING id
                """,
                Long.class,
                "enc-c-" + tag,
                "hmac-c-" + tag);
        Long patientId = jdbc.queryForObject(
                """
                INSERT INTO public.patients (user_id, full_name_ciphertext)
                VALUES (?, ?)
                RETURNING id
                """,
                Long.class,
                customerUserId,
                "enc-name-" + tag);

        Long doctorUserId = jdbc.queryForObject(
                """
                INSERT INTO public.users (email_ciphertext, email_hmac, password_hash, role, account_status)
                VALUES (?, ?, 'not-a-real-hash', 'DOCTOR', 'ACTIVE')
                RETURNING id
                """,
                Long.class,
                "enc-d-" + tag,
                "hmac-d-" + tag);
        Long specId = jdbc.queryForObject(
                """
                INSERT INTO public.specialisations (name, description, active)
                VALUES (?, 'desc', TRUE)
                RETURNING id
                """,
                Long.class,
                "Spec-" + tag);
        Long doctorId = jdbc.queryForObject(
                """
                INSERT INTO public.doctors (user_id, specialisation_id, display_name, slmc_number, active)
                VALUES (?, ?, 'Dr. Test', ?, TRUE)
                RETURNING id
                """,
                Long.class,
                doctorUserId,
                specId,
                "SLMC-" + tag.substring(0, 8));
        Long sessionId = jdbc.queryForObject(
                """
                INSERT INTO public.sessions (
                    doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient, fee,
                    delay_minutes, next_appointment_number, current_appointment_number, status
                )
                VALUES (?, NULL, ?, ?, ?, 'ONLINE', 10, 15, 2500.00, 0, 2, 0, 'OPEN')
                RETURNING id
                """,
                Long.class,
                doctorId,
                LocalDate.of(2032, 8, 1),
                LocalTime.of(9, 0),
                LocalTime.of(12, 0));
        jdbc.update(
                """
                INSERT INTO public.appointments (
                    patient_id, session_id, appointment_number, booking_reference,
                    status, payment_status
                )
                VALUES (?, ?, 1, ?, 'BOOKED', 'pending')
                """,
                patientId,
                sessionId,
                "MC-" + tag.substring(0, 12));
        jdbc.update(
                """
                INSERT INTO public.notifications (user_id, notification_type, message, is_read)
                VALUES (?, 'BOOKING_CONFIRMED', 'Booking confirmed', FALSE)
                """,
                customerUserId);

        CustomerDashboardResponse response = dashboardService.getMyDashboard(customerUserId);
        String json = objectMapper.writeValueAsString(response);

        assertThat(response.totalAppointments()).isEqualTo(1);
        assertThat(response.upcomingAppointments()).isEqualTo(1);
        assertThat(response.unreadNotifications()).isEqualTo(1);
        assertThat(json).contains("Dr. Test");
    }
}
