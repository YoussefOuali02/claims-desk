package dev.claimsdesk.claims.policy;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import dev.claimsdesk.claims.web.ApiException;

/** The only way to the policy service. When it does not answer, the caller is told to try again. */
@Component
public class PolicyClient {

    private static final Logger log = LoggerFactory.getLogger(PolicyClient.class);
    private static final Duration PATIENCE = Duration.ofSeconds(3);

    private final RestClient http;

    PolicyClient(@Value("${app.policy-url}") String url, @Value("${app.service-token:}") String token) {
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(PATIENCE)
                .build());
        requests.setReadTimeout(PATIENCE);
        this.http = RestClient.builder()
                .baseUrl(url)
                .requestFactory(requests)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
    }

    public List<PolicyView> ofHolder(String username) {
        return answered(() -> http.get().uri("/internal/policies?holder={holder}", username).retrieve()
                .body(new ParameterizedTypeReference<List<Policy>>() {
                }))
                .stream().map(Policy::view).toList();
    }

    public Optional<Policy> find(String number) {
        return answered(() -> {
            try {
                return Optional.of(http.get().uri("/internal/policies/{number}", number).retrieve()
                        .body(Policy.class));
            } catch (HttpClientErrorException.NotFound missing) {
                return Optional.empty();
            }
        });
    }

    public PayoutQuote quote(String number, BigDecimal amount) {
        return answered(() -> http.get()
                .uri("/internal/payout-quote?policy={number}&amount={amount}", number, amount.toPlainString())
                .retrieve()
                .body(PayoutQuote.class));
    }

    private <T> T answered(Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientException failure) {
            log.warn("The policy service did not answer: {}", failure.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The policy service is not answering. Try again later.", null);
        }
    }
}
