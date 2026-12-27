package dev.claimsdesk.claims.file;

import dev.claimsdesk.claims.web.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Keeps uploads on disk under random names. The type is decided from the bytes, never from the client. */
@Component
public class FileStore {

    public static final int MAX_FILES = 5;

    private record Signature(String contentType, byte[] start) {
    }

    private static final List<Signature> ALLOWED = List.of(
            new Signature("image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
            new Signature("image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}),
            new Signature("application/pdf", new byte[] {'%', 'P', 'D', 'F', '-'}));

    private final Path directory;

    FileStore(@Value("${app.upload-dir}") String directory) throws IOException {
        this.directory = Files.createDirectories(Path.of(directory));
    }

    /** Rejects the whole batch if any file is unacceptable, so call this before saving the first one. */
    public void validate(List<MultipartFile> files) {
        if (files.size() > MAX_FILES) {
            throw ApiException.badRequest("files", "Attach at most " + MAX_FILES + " files");
        }
        files.forEach(this::contentType);
    }

    public StoredFile save(MultipartFile file) {
        String contentType = contentType(file);
        String key = UUID.randomUUID().toString();
        try (InputStream content = file.getInputStream()) {
            Files.copy(content, directory.resolve(key));
        } catch (IOException e) {
            delete(key); // whatever was written before the disk refused the rest
            throw new UncheckedIOException(e);
        }
        return new StoredFile(key, displayName(file.getOriginalFilename()), contentType, file.getSize());
    }

    public Resource load(String key) {
        return new FileSystemResource(directory.resolve(key));
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(directory.resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String contentType(MultipartFile file) {
        try (InputStream content = file.getInputStream()) {
            byte[] start = content.readNBytes(8);
            return ALLOWED.stream()
                    .filter(signature -> start.length >= signature.start().length && Arrays.equals(
                            signature.start(), Arrays.copyOf(start, signature.start().length)))
                    .map(Signature::contentType)
                    .findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                            "Only JPEG, PNG and PDF files are accepted", "files"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The client's file name is only ever shown, never used as a path. */
    private static String displayName(String original) {
        String name = original == null ? "" : original.replaceAll("^.*[/\\\\]", "").replaceAll("\\p{Cntrl}", "");
        if (name.isBlank()) {
            return "file";
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }
}
