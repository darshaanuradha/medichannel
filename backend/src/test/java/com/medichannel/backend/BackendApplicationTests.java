package com.medichannel.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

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
class BackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
