package com.training.tracking.service;

import com.training.tracking.observability.Outcomes;
import com.training.tracking.repository.ExerciseImageRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Each upload counts once, under the outcome its refusal names, or as an error when we broke. */
class ImageUploadMetricsTest {

    private final ExerciseImageRepository repository = mock(ExerciseImageRepository.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final ExerciseImageService service = new ExerciseImageService(repository,
            new ImageUploadMetrics(meterRegistry), 10, DataSize.ofMegabytes(10));

    @Test
    void aFailureOnOurSideCountsAsAnError() throws IOException {
        when(repository.save(any())).thenThrow(new DataAccessResourceFailureException("down"));

        assertThatThrownBy(() -> service.storeLibraryPhoto(file(jpeg())))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(uploads(Outcomes.ERROR)).isEqualTo(1);
        assertThat(uploads(ImageUploadMetrics.INVALID)).isZero();
    }

    @Test
    void aRefusalCountsUnderItsOwnOutcome() {
        assertThatThrownBy(() -> service.storeLibraryPhoto(file("kein Bild".getBytes())));

        assertThat(uploads(ImageUploadMetrics.INVALID)).isEqualTo(1);
        assertThat(uploads(Outcomes.ERROR)).isZero();
    }

    private double uploads(String outcome) {
        return meterRegistry.get(ImageUploadMetrics.METRIC).tag(Outcomes.LABEL, outcome).counter().count();
    }

    private static MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("file", "photo.jpg", "image/jpeg", bytes);
    }

    private static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        return out.toByteArray();
    }
}
