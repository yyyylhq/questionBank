package com.questionbank.question;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!test-offline")
class LocalImageStorage implements ImageStorage {
    private final Path root;

    LocalImageStorage(@Value("${question-bank.images.directory:}") String directory) {
        this.root = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
    }

    @Override
    public void write(String key, byte[] bytes) throws IOException {
        Path target = path(key);
        Files.createDirectories(root);
        Path staging = Files.createTempFile(root, "upload-", ".tmp");
        try {
            Files.write(staging, bytes);
            Files.move(staging, target);
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    @Override
    public byte[] read(String key) throws IOException {
        return Files.readAllBytes(path(key));
    }

    @Override
    public void delete(String key) throws IOException {
        Files.deleteIfExists(path(key));
    }

    private Path path(String key) throws IOException {
        if (root == null || !key.matches("[0-9a-f-]{36}")) {
            throw new IOException("Image storage is unavailable or the object key is invalid");
        }
        return root.resolve(key);
    }
}
