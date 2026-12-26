package com.julnow.auth.client;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.julnow.auth.security.InternalSecretFilter;

// Never call it inside a transaction: listing-service asks for the plan again and must see the saved one
@Component
public class ListingClient {

    private static final Logger log = LoggerFactory.getLogger(ListingClient.class);

    private final RestClient restClient;

    public ListingClient(@Value("${julnow.listing-service.url}") String url,
                         @Value("${julnow.internal.secret}") String secret) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < InternalSecretFilter.MIN_SECRET_BYTES) {
            throw new IllegalStateException("INTERNAL_API_SECRET must be at least "
                    + InternalSecretFilter.MIN_SECRET_BYTES + " bytes long");
        }
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        // listing-service asks auth-service too, and waits up to 7 seconds for it
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .baseUrl(url)
                .defaultHeader(InternalSecretFilter.INTERNAL_SECRET, secret)
                .requestFactory(requestFactory)
                .build();
    }

    public ListingCallResult pause(Long ownerId) {
        return send(ownerId, "pause");
    }

    public ListingCallResult reinstate(Long ownerId) {
        return send(ownerId, "reinstate");
    }

    // Never throws, the billing job sends a failed call again
    private ListingCallResult send(Long ownerId, String action) {
        try {
            restClient.post().uri("/internal/owners/{id}/listings/{action}", ownerId, action)
                    .retrieve().toBodilessEntity();
            return ListingCallResult.OK;
        } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
            log.warn("listing-service did not answer the {} of owner {}: {}", action, ownerId, e.getMessage());
            return ListingCallResult.NO_ANSWER;
        } catch (RestClientException e) {
            log.warn("Could not {} the listings of owner {}: {}", action, ownerId, e.getMessage());
            return ListingCallResult.FAILED;
        }
    }
}
