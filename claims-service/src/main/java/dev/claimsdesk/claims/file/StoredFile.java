package dev.claimsdesk.claims.file;

public record StoredFile(String key, String name, String contentType, long size) {
}
