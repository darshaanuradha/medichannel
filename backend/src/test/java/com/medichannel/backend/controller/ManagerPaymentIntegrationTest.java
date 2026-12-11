package com.medichannel.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.PersonalDataEncryptionService;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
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
        "medichannel.security.jwt.issuer=medichannel-test",
        "medichannel.security.jwt.audience=medichannel-api",
        "medichannel.security.jwt.expiration=PT15M"
})
@Transactional
class ManagerPaymentIntegrationTest {

    @DynamicPropertySource
    static void jwtKeys(DynamicPropertyRegistry registry) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        String privatePem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
        String publicPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getEncoder().encodeToString(pair.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----";
        registry.add("medichannel.security.jwt.private-key-pem", () -> privatePem);
        registry.add("medichannel.security.jwt.public-key-pem", () -> publicPem);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PersonalDataEncryptionService personalDataEncryptionService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void managerCanRecordPaymentForCompletedPendingAppointment() throws Exception {
        String tag = UUID.randomUUID().toString();
        Long managerUserId = jdbc.queryForObject(
                """
                INSERT INTO public.users (email_ciphertext, email_hmac, password_hash, role, account_status)
                VALUES (?, ?, 'not-a-real-hash', 'MANAGER', 'ACTIVE')
                RETURNING id
                """,
                Long.class,
                "enc-m-" + tag,
                "hmac-m-" + tag);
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
                personalDataEncryptionService.encrypt("Kavindu Perera"));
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
                VALUES (?, ?, 'Dr. PayTest', ?, TRUE)
                RETURNING id
                """,
                Long.class,
                doctorUserId,
                specId,
                "SLMC-" + tag.substring(0, 8));
        Long roomId = jdbc.queryForObject(
                """
                INSERT INTO public.rooms (room_number, location, active)
                VALUES (?, 'Floor 1', TRUE)
                RETURNING id
                """,
                Long.class,
                "R-" + tag.substring(0, 6));
        Long sessionId = jdbc.queryForObject(
                """
                INSERT INTO public.sessions (
                    doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient, fee,
                    delay_minutes, next_appointment_number, current_appointment_number, status
                )
                VALUES (?, ?, ?, ?, ?, 'PHYSICAL', 20, 15, 2500.00, 0, 2, 1, 'IN_PROGRESS')
                RETURNING id
                """,
                Long.class,
                doctorId,
                roomId,
                LocalDate.of(2032, 8, 2),
                LocalTime.of(13, 0),
                LocalTime.of(15, 0));
        Long appointmentId = jdbc.queryForObject(
                """
                INSERT INTO public.appointments (
                    patient_id, session_id, appointment_number, booking_reference,
                    status, payment_status
                )
                VALUES (?, ?, 1, ?, 'COMPLETED', 'pending')
                RETURNING id
                """,
                Long.class,
                patientId,
                sessionId,
                "MC-" + tag.substring(0, 12));

        String token = jwtService.generateToken(String.valueOf(managerUserId), "MANAGER");

        MvcResult result = mockMvc.perform(post("/api/v1/manager/appointments/{id}/payment", appointmentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 2500,
                                  "paymentMethod": "CASH",
                                  "paymentStatus": "PAID"
                                }
                                """))
                .andReturn();

        assertThat(result.getResponse().getStatus())
                .withFailMessage("Expected 201 but got %d with body: %s",
                        result.getResponse().getStatus(),
                        result.getResponse().getContentAsString())
                .isEqualTo(201);
        assertThat(result.getResponse().getContentAsString()).contains("\"paymentStatus\":\"paid\"");
    }
}
