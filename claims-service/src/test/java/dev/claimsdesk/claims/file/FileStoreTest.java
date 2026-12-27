package dev.claimsdesk.claims.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class FileStoreTest {

    @TempDir
    Path directory;

    @Test
    void anUploadThatCannotBeWrittenWholeLeavesNothingBehind() throws IOException {
        var store = new FileStore(directory.toString());
        // Gives the first bytes of a JPEG, then fails, as a write to a full disk would.
        var upload = new MockMultipartFile("files", "leak.jpg", "image/jpeg", new byte[0]) {
            @Override
            public InputStream getInputStream() {
                byte[] start = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4};
                return new SequenceInputStream(new ByteArrayInputStream(start), new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("No space left on device");
                    }
                });
            }
        };

        assertThatThrownBy(() -> store.save(upload)).isInstanceOf(UncheckedIOException.class);

        assertThat(directory).isEmptyDirectory();
    }
}
