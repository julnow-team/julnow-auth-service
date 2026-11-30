package com.julnow.auth.auth;

// Sends a code to the user. Only a log sender exists for now (dev profile)
public interface OtpSender {

    void send(String destination, String code);
}
