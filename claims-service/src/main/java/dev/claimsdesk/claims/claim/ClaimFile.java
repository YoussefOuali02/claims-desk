package dev.claimsdesk.claims.claim;

import dev.claimsdesk.claims.file.StoredFile;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class ClaimFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long claimId;
    private String storageKey;
    private String name;
    private String contentType;
    private long size;

    protected ClaimFile() {
    }

    ClaimFile(Long claimId, StoredFile stored) {
        this.claimId = claimId;
        this.storageKey = stored.key();
        this.name = stored.name();
        this.contentType = stored.contentType();
        this.size = stored.size();
    }

    public Long getId() {
        return id;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getName() {
        return name;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSize() {
        return size;
    }
}
