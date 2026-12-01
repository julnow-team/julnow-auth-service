package com.julnow.auth;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.julnow.auth.service.service.OtpSender;

@SpringBootTest
@ActiveProfiles("test")
class AuthServiceApplicationTests {

	// Only the dev profile has a real sender
	@MockitoBean
	private OtpSender otpSender;

	@Test
	void contextLoads() {
	}

}
