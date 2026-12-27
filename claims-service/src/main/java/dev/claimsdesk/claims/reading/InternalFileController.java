package dev.claimsdesk.claims.reading;

import dev.claimsdesk.claims.claim.ClaimFile;
import dev.claimsdesk.claims.claim.ClaimFileRepository;
import dev.claimsdesk.claims.file.FileStore;
import dev.claimsdesk.claims.web.ApiException;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** How the AI service gets the files. Guarded by the service token, see SecurityConfig. */
@RestController
class InternalFileController {

    private final ClaimFileRepository files;
    private final FileStore store;

    InternalFileController(ClaimFileRepository files, FileStore store) {
        this.files = files;
        this.store = store;
    }

    @GetMapping("/internal/claims/{claimId}/files/{fileId}")
    ResponseEntity<Resource> download(@PathVariable Long claimId, @PathVariable Long fileId) {
        ClaimFile file = files.findByIdAndClaimId(fileId, claimId)
                .orElseThrow(() -> ApiException.notFound("No such file"));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.getContentType()))
                .body(store.load(file.getStorageKey()));
    }
}
