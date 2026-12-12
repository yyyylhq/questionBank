package com.questionbank.question;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.questionbank.common.ApiResponse;
import com.questionbank.user.service.SubjectScopeService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Profile("!test-offline")
@RequestMapping("/api/files")
class ImageController {
    record UploadedImage(String id) {}

    private final ImageResources images;

    private final ReviewAccess access;

    private final SubjectScopeService scopes;

    ImageController(ImageResources images, ReviewAccess access, SubjectScopeService scopes) {
        this.scopes = scopes;
        this.images = images;
        this.access = access;
    }

    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'UPLOADER')")
    ApiResponse<UploadedImage> upload(@RequestParam MultipartFile file, JwtAuthenticationToken actor)
            throws IOException {
        if (!hasRole(actor, "ADMIN") && !scopes.canUpload(Long.parseLong(actor.getName()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "尚未分配上传范围");
        }
        return ApiResponse.success(new UploadedImage(images.upload(
                Long.parseLong(actor.getName()), file.getOriginalFilename(), file.getBytes())));
    }

    @GetMapping("/{id}")
    ResponseEntity<byte[]> read(@PathVariable long id, @RequestParam(defaultValue = "false") boolean download,
                                JwtAuthenticationToken actor) {
        var image = images.read(id, Long.parseLong(actor.getName()),
                hasRole(actor, "ADMIN"), access.enabled(actor) ? access.reviewer(actor) : null);
        var disposition = download ? ContentDisposition.attachment() : ContentDisposition.inline();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.mediaType()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", disposition.filename(image.name(), StandardCharsets.UTF_8).build().toString())
                .body(image.bytes());
    }

    @GetMapping("/cleanup-candidates")
    @PreAuthorize("hasRole('ADMIN')")
    ApiResponse<List<ImageResources.CleanupCandidate>> candidates() {
        return ApiResponse.success(images.candidates());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    ApiResponse<Boolean> reclaim(@PathVariable long id) {
        return ApiResponse.success(images.reclaim(id));
    }

    static boolean hasRole(JwtAuthenticationToken actor, String role) {
        return actor.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}
