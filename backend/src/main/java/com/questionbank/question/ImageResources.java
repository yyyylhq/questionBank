package com.questionbank.question;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("!test-offline")
class ImageResources {
    static final int LIMIT = 5 * 1024 * 1024;

    record Metadata(String key, String name, String mediaType) {}
    record Image(String name, String mediaType, byte[] bytes) {}

    private final JdbcClient db;
    private final ImageStorage storage;
    private final TransactionTemplate transaction;

    ImageResources(JdbcClient db, ImageStorage storage, PlatformTransactionManager transactions) {
        this.db = db;
        this.storage = storage;
        this.transaction = new TransactionTemplate(transactions);
    }

    String upload(long user, String filename, byte[] bytes) {
        String media = detect(bytes);
        String name = nameForDatabase(filename);
        if (name.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "图片名称过长");
        }
        String key = UUID.randomUUID().toString();
        try {
            storage.write(key, bytes);
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "图片存储暂不可用", failure);
        }
        try {
            return transaction.execute(status -> {
                var id = new GeneratedKeyHolder();
                db.sql("""
                        INSERT INTO file_resource(storage_key, original_name, media_type, size_bytes, uploaded_by)
                        VALUES (?, ?, ?, ?, ?)
                        """).params(key, name, media, bytes.length, user).update(id, "id");
                return id.getKey().toString();
            });
        } catch (RuntimeException failure) {
            // A failed commit can have an unknown outcome. Preserve the object if a row exists.
            try {
                if (db.sql("SELECT id FROM file_resource WHERE storage_key = ?").param(key)
                        .query(Long.class).optional().isEmpty()) {
                    storage.delete(key);
                }
            } catch (IOException | RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private static String nameForDatabase(String filename) {
        return filename == null || filename.isBlank() ? "image" :
                filename.replaceAll("[\\p{Cntrl}/\\\\]", "_");
    }

    Image read(long id, long user, boolean admin, ReviewAccess.Reviewer reviewer) {
        var metadata = db.sql("""
                SELECT f.storage_key, f.original_name, f.media_type FROM file_resource f
                WHERE f.id = ? AND f.storage_status = 'AVAILABLE'
                AND (f.uploaded_by = ? OR ? OR EXISTS (
                    SELECT 1 FROM question_version_resource r
                    JOIN question_version v ON v.id = r.question_version_id
                    JOIN question q ON q.id = v.question_id
                    WHERE r.file_resource_id = f.id AND q.is_deleted = 0 AND
                        (q.created_by = ? OR (v.status = 'APPROVED' AND q.current_version_id = v.id)
                            OR (? AND v.status = 'PENDING' AND %s AND (NOT ? OR (q.created_by<>? AND v.created_by<>?))))
                ))
                """.formatted(ReviewAccess.SUBJECT_ALLOWED))
                .params(id, user, admin, user, reviewer != null, admin, user,
                        reviewer != null && reviewer.excludesOwn(), user, user)
                .query((rs, row) -> new Metadata(rs.getString(1), rs.getString(2), rs.getString(3)))
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "图片不存在"));
        try {
            return new Image(metadata.name(), metadata.mediaType(), storage.read(metadata.key()));
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "无法读取图片", failure);
        }
    }

    record CleanupCandidate(String id, String name, String status, String updatedAt) {}

    List<CleanupCandidate> candidates() {
        return db.sql("""
                SELECT f.id,f.original_name,f.storage_status,f.updated_at FROM file_resource f
                WHERE (f.storage_status='DELETE_PENDING' OR f.updated_at < CURRENT_TIMESTAMP(6) - INTERVAL 24 HOUR)
                    AND NOT EXISTS(SELECT 1 FROM question_version_resource r WHERE r.file_resource_id=f.id)
                ORDER BY f.updated_at,f.id LIMIT 100
                """).query((r, n) -> new CleanupCandidate(r.getString(1), r.getString(2), r.getString(3), r.getString(4)))
                .list();
    }

    boolean reclaim(long id) {
        String key = transaction.execute(status -> {
            var candidate = db.sql("""
                    SELECT storage_key FROM file_resource WHERE id=? AND
                        (storage_status='DELETE_PENDING' OR updated_at < CURRENT_TIMESTAMP(6) - INTERVAL 24 HOUR)
                    FOR UPDATE
                    """).param(id).query(String.class).optional();
            if (candidate.isEmpty() || referenced(id)) return null;
            db.sql("UPDATE file_resource SET storage_status='DELETE_PENDING' WHERE id=?").param(id).update();
            return candidate.orElseThrow();
        });
        if (key == null) return false;
        try {
            storage.delete(key);
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "图片删除失败，可以重试", failure);
        }
        return Boolean.TRUE.equals(transaction.execute(status -> {
            var pending = db.sql("SELECT id FROM file_resource WHERE id=? AND storage_status='DELETE_PENDING' FOR UPDATE")
                    .param(id).query(Long.class).optional();
            if (pending.isEmpty()) return true;
            if (referenced(id)) return false;
            db.sql("DELETE FROM file_resource WHERE id=?").param(id).update();
            return true;
        }));
    }

    private boolean referenced(long id) {
        return db.sql("SELECT id FROM question_version_resource WHERE file_resource_id=? LIMIT 1 FOR UPDATE")
                .param(id).query(Long.class).optional().isPresent();
    }

    static String detect(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "图片不能为空，且单张不得超过 5 MiB");
        }
        if (bytes.length >= 24 && (bytes[0] & 255) == 137 && starts(bytes, 1, "PNG\r\n\u001a\n")
                && starts(bytes, 12, "IHDR")) {
            return standardImage(bytes, "png");
        }
        if (bytes.length >= 5 && (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216
                && (bytes[2] & 255) == 255 && (bytes[bytes.length - 2] & 255) == 255
                && (bytes[bytes.length - 1] & 255) == 217) {
            return standardImage(bytes, "jpeg");
        }
        if (bytes.length >= 14 && (starts(bytes, 0, "GIF87a") || starts(bytes, 0, "GIF89a"))) {
            return standardImage(bytes, "gif");
        }
        if (bytes.length >= 20 && starts(bytes, 0, "RIFF") && starts(bytes, 8, "WEBP")
                && (starts(bytes, 12, "VP8 ") || starts(bytes, 12, "VP8L") || starts(bytes, 12, "VP8X"))) {
            long containerSize = littleEndianUint(bytes, 4);
            long chunkSize = littleEndianUint(bytes, 16);
            if (containerSize + 8 == bytes.length && chunkSize > 0 && 20 + chunkSize + (chunkSize & 1) <= bytes.length) {
                return "image/webp";
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "仅支持有效的 PNG、JPEG、WEBP 和 GIF 图片");
    }

    private static String standardImage(byte[] bytes, String format) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReadersByFormatName(format);
            if (readers.hasNext()) {
                var reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (width > 0 && height > 0 && (long) width * height <= 25_000_000 && reader.read(0) != null) {
                        return "image/" + format;
                    }
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException failure) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "图片内容无效", failure);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "图片内容无效或像素超过限制");
    }

    private static long littleEndianUint(byte[] bytes, int offset) {
        return Integer.toUnsignedLong(java.nio.ByteBuffer.wrap(bytes, offset, 4)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt());
    }

    private static boolean starts(byte[] bytes, int offset, String value) {
        byte[] signature = value.getBytes(StandardCharsets.US_ASCII);
        return java.util.Arrays.equals(bytes, offset, offset + signature.length, signature, 0, signature.length);
    }
}
