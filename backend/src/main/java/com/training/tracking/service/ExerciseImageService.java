package com.training.tracking.service;

import com.training.tracking.domain.ExerciseImage;
import com.training.tracking.observability.Outcomes;
import com.training.tracking.repository.ExerciseImageRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Setup photos for exercises. The client downscales and re-encodes before uploading, so what
 * arrives here is already a small JPEG; the limits below are the backstop for anything else.
 */
@Service
public class ExerciseImageService {

    /** A 12 MP phone photo passes; a header claiming far more is a decompression bomb, not a photo. */
    private static final long MAX_PIXELS = 40_000_000L;

    /** The formats ImageIO can verify, mapped from what its readers report to what we store. */
    private static final Map<String, String> CONTENT_TYPE_BY_FORMAT =
            Map.of("jpeg", "image/jpeg", "jpg", "image/jpeg", "png", "image/png");

    /**
     * How long a user's freshly uploaded image is spared by the orphan sweep. A plan being edited
     * holds its new pictures on the device until it is saved, which can be days later when the app
     * was closed or offline in between.
     */
    private static final Duration UPLOAD_GRACE = Duration.ofDays(7);

    /** The same for a library photo, which the admin assigns to an entry right after uploading. */
    private static final Duration LIBRARY_UPLOAD_GRACE = Duration.ofHours(1);

    private final ExerciseImageRepository repository;
    private final ImageUploadMetrics uploadMetrics;
    private final int maxCount;
    private final DataSize maxTotalSize;

    public ExerciseImageService(ExerciseImageRepository repository,
                                ImageUploadMetrics uploadMetrics,
                                @Value("${app.images.max-count}") int maxCount,
                                @Value("${app.images.max-total-size}") DataSize maxTotalSize) {
        this.repository = repository;
        this.uploadMetrics = uploadMetrics;
        this.maxCount = maxCount;
        this.maxTotalSize = maxTotalSize;
    }

    @Transactional
    public ExerciseImage store(Long userId, MultipartFile file) {
        return counted(() -> {
            byte[] bytes = readChecked(file);
            Format format = probe(bytes);
            requireQuota(userId, bytes.length);
            return save(userId, format, bytes);
        });
    }

    /**
     * A library photo for a built-in entry, owned by no account; the caller makes sure an admin is
     * asking. No quota, since it belongs to no one; one never assigned to an entry goes with the next
     * {@link #collectLibraryOrphans()} after the upload grace.
     */
    @Transactional
    public ExerciseImage storeLibraryPhoto(MultipartFile file) {
        return counted(() -> {
            byte[] bytes = readChecked(file);
            return save(null, probe(bytes), bytes);
        });
    }

    /** Counts each upload once: by the outcome its refusal names, or as an error if something broke. */
    private ExerciseImage counted(Supplier<ExerciseImage> upload) {
        try {
            ExerciseImage image = upload.get();
            uploadMetrics.record(Outcomes.SUCCESS);
            return image;
        } catch (RefusedUpload ex) {
            uploadMetrics.record(ex.outcome);
            throw ex;
        } catch (RuntimeException ex) {
            uploadMetrics.record(Outcomes.ERROR);
            throw ex;
        }
    }

    private ExerciseImage save(Long userId, Format format, byte[] bytes) {
        ExerciseImage image = new ExerciseImage();
        image.setId(UUID.randomUUID());
        image.setUserId(userId);
        image.setContentType(format.contentType());
        image.setByteSize(bytes.length);
        image.setWidth(format.width());
        image.setHeight(format.height());
        image.setData(bytes);
        image.setCreatedAt(Instant.now());
        return repository.save(image);
    }

    /**
     * Copies pictures into {@code userId}'s own, in the given order, and returns the copies' ids.
     * The caller decides the user may have them; from then on the copies are theirs, so reading
     * them back needs no exception to the owner scope. Each counts against the quota like an
     * upload, and like an upload it is spared by the sweep until the plan that uses it is saved.
     */
    @Transactional
    public List<UUID> copyTo(Long userId, List<UUID> sourceIds) {
        Map<UUID, ExerciseImage> sources = repository.findAllById(sourceIds).stream()
                .collect(Collectors.toMap(ExerciseImage::getId, Function.identity()));
        List<UUID> copies = new ArrayList<>();
        for (UUID sourceId : sourceIds) {
            ExerciseImage source = sources.get(sourceId);
            if (source == null) {
                continue;
            }
            requireQuota(userId, source.getByteSize());
            ExerciseImage copy = new ExerciseImage();
            copy.setId(UUID.randomUUID());
            copy.setUserId(userId);
            copy.setContentType(source.getContentType());
            copy.setByteSize(source.getByteSize());
            copy.setWidth(source.getWidth());
            copy.setHeight(source.getHeight());
            copy.setData(source.getData());
            copy.setCreatedAt(Instant.now());
            copies.add(repository.save(copy).getId());
        }
        return copies;
    }

    /** The user's own picture or a library photo, which every logged-in user may see. */
    @Transactional(readOnly = true)
    public ExerciseImage load(Long userId, UUID id) {
        // 404 rather than 403 for someone else's image: whether that id exists is not their business.
        return repository.findReadable(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such image"));
    }

    /** Rejects ids that aren't library photos, so a built-in entry never shows a user's own picture. */
    public void requireLibraryPhotos(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        Set<UUID> library = new HashSet<>(repository.findLibraryIds(ids));
        for (UUID id : ids) {
            if (!library.contains(id)) {
                throw badRequest("unknown library photo " + id);
            }
        }
    }

    /**
     * Rejects ids this user doesn't own. Without it a plan could name any id and read a stranger's
     * picture back through its own {@code GET /api/state}.
     */
    public void requireOwnership(Long userId, Collection<UUID> ids) {
        Set<UUID> owned = ownedIds(userId, ids);
        for (UUID id : ids) {
            if (!owned.contains(id)) {
                throw badRequest("unknown image " + id);
            }
        }
    }

    /** The ids among {@code ids} that are this user's own pictures. */
    public Set<UUID> ownedIds(Long userId, Collection<UUID> ids) {
        return ids.isEmpty() ? Set.of() : new HashSet<>(repository.findOwnedIds(userId, ids));
    }

    /** Called after a plan save has re-inserted the exercises that hold the surviving references. */
    public void collectOrphans(Long userId) {
        repository.deleteUnreferenced(userId, Instant.now().minus(UPLOAD_GRACE));
    }

    /** Called once built-in entries have changed which library photos they show. */
    public void collectLibraryOrphans() {
        repository.deleteUnreferencedLibraryPhotos(Instant.now().minus(LIBRARY_UPLOAD_GRACE));
    }

    /**
     * Pictures not yet referenced by the plan count too, or a client that uploads and never saves
     * could fill the disk. They are swept before refusing, so replacing old photos isn't blocked by
     * pictures nothing points at any more. Two uploads at the same moment can both pass and end one
     * picture over; a quota doesn't need to be exact.
     */
    private void requireQuota(Long userId, long incomingBytes) {
        if (fitsQuota(userId, incomingBytes)) {
            return;
        }
        collectOrphans(userId);
        if (!fitsQuota(userId, incomingBytes)) {
            throw new RefusedUpload(HttpStatus.CONFLICT, ImageUploadMetrics.QUOTA, "image quota reached: at most "
                    + maxCount + " images and " + maxTotalSize.toMegabytes() + " MB per user");
        }
    }

    private boolean fitsQuota(Long userId, long incomingBytes) {
        return repository.countByUserId(userId) < maxCount
                && repository.sumByteSizeByUserId(userId) + incomingBytes <= maxTotalSize.toBytes();
    }

    public static UUID parseId(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            throw badRequest("malformed image id " + raw);
        }
    }

    private static byte[] readChecked(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw invalidUpload("no image uploaded");
        }
        if (file.getSize() > ExerciseImage.MAX_BYTES) {
            // 413 like a body over the multipart limit (UploadLimitHandler), so too large is one status.
            throw new RefusedUpload(HttpStatus.CONTENT_TOO_LARGE, ImageUploadMetrics.TOO_LARGE,
                    "image must be at most " + (ExerciseImage.MAX_BYTES / 1024) + " KB");
        }
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw invalidUpload("could not read the uploaded image");
        }
    }

    /**
     * Reads the header only. That is enough to prove the bytes really are an image of a format we
     * accept — a renamed PDF has no reader — and yields the dimensions without decoding megapixels
     * into memory. The stored content type comes from what the reader recognised rather than from
     * the client's header, so it always describes the bytes.
     */
    private static Format probe(byte[] bytes) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw invalidUpload("unsupported image format — use JPEG or PNG");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                String contentType = CONTENT_TYPE_BY_FORMAT
                        .get(reader.getFormatName().toLowerCase(Locale.ROOT));
                if (contentType == null) {
                    throw invalidUpload("unsupported image format — use JPEG or PNG");
                }
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) {
                    throw invalidUpload("image is too large: " + width + "x" + height);
                }
                return new Format(contentType, width, height);
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw invalidUpload("could not read the uploaded image");
        }
    }

    private record Format(String contentType, int width, int height) {
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static RefusedUpload invalidUpload(String message) {
        return new RefusedUpload(HttpStatus.BAD_REQUEST, ImageUploadMetrics.INVALID, message);
    }

    /** An upload turned down, with the {@code images.upload} outcome it counts as. */
    private static final class RefusedUpload extends ResponseStatusException {

        private final String outcome;

        RefusedUpload(HttpStatus status, String outcome, String reason) {
            super(status, reason);
            this.outcome = outcome;
        }
    }
}
