package dev.claimsdesk.claims.reading;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For the handler only, see SecurityConfig. */
@RestController
@RequestMapping("/api/claims/{claimId}/reading")
class ReadingController {

    private final ReadingService readings;

    ReadingController(ReadingService readings) {
        this.readings = readings;
    }

    @GetMapping
    ReadingView newest(@PathVariable Long claimId) {
        return readings.newest(claimId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    void readAgain(@PathVariable Long claimId) {
        readings.readAgain(claimId);
    }
}
