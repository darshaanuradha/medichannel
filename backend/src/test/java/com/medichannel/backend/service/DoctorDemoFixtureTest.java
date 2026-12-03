package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.medichannel.backend.dto.DoctorAppointmentResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.annotation.Transactional;

/** Loads the DR-07 demo fixture into the test database and checks it works. Rolled back. */
@SpringBootTest
@Transactional
class DoctorDemoFixtureTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DoctorQueueService queue;

    @Test
    void demoFixtureLoadsWithForeignKeysIntactAndQueueWorks() {
        jdbc.execute((java.sql.Connection connection) -> {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("fixtures/doctor-demo.sql"));
            return null;
        });

        long doctorUserId = jdbc.queryForObject(
                "select id from users where email_hmac = 'demo-doctor-hmac'", Long.class);
        long sessionId = jdbc.queryForObject("""
                select s.id from sessions s join doctors d on d.id = s.doctor_id
                where d.slmc_number = 'DEMO-SLMC-0001'
                """, Long.class);
        Long appointmentCount = jdbc.queryForObject(
                "select count(*) from appointments where session_id = ?", Long.class, sessionId);
        assertThat(appointmentCount).isEqualTo(3);

        DoctorAppointmentResponse called = queue.callNext(doctorUserId, sessionId);
        assertThat(called.appointmentNumber()).isEqualTo(1);
    }
}
