package com.julnow.auth.service.serviceImpl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.julnow.auth.service.service.OtpSender;

// Dev only: writes the code to the log instead of sending an email
@Component
@Profile("dev")
public class LogOtpSender implements OtpSender {

    private static final Logger log = LoggerFactory.getLogger(LogOtpSender.class);

    @Override
    public void send(String destination, String code) {
        log.info("OTP for {}: {}", destination, code);
    }
}
