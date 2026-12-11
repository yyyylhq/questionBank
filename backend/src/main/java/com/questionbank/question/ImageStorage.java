package com.questionbank.question;

import java.io.IOException;

public interface ImageStorage {
    void write(String key, byte[] bytes) throws IOException;

    byte[] read(String key) throws IOException;

    void delete(String key) throws IOException;
}
