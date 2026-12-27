package dev.claimsdesk.claims.claim;

import dev.claimsdesk.claims.auth.AppUser;
import dev.claimsdesk.claims.auth.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/claims")
class ClaimController {

    private final ClaimService claims;

    ClaimController(ClaimService claims) {
        this.claims = claims;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ClaimDetail file(@CurrentUser AppUser user,
            @Valid @RequestPart("claim") NewClaim claim,
            @RequestPart(name = "files", required = false) List<MultipartFile> files) {
        return claims.file(user, claim, files == null ? List.of() : files);
    }
}
