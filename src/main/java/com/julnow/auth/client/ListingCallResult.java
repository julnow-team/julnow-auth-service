package com.julnow.auth.client;

public enum ListingCallResult {
    OK,
    // listing-service answered with an error, for example for this owner only
    FAILED,
    // Down or too slow
    NO_ANSWER
}
