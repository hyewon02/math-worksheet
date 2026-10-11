package com.mathworksheet.ocr.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Iterator;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.ocr.domain.SourceImage;
import com.mathworksheet.ocr.repository.SourceImageRepository;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ReviewStatus;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.storage.ImageStorage;

/**
 * 원본 사진 축소(설계서 5장 6단계, 10장 디스크·백업 용량). 사진의 나누기를 확정했고 그 사진에서 나온 문제가 모두 검수 완료되어
 * 하루가 지나면 원본을 긴 변 2000px로 줄여 보관한다(사용자 결정 10-11: 검수 직후 그림을 다시 자를 여유).
 * <p>
 * 문제 영역·그림 추천 좌표는 처음 사진(Mathpix) 기준 그대로 두고, 줄인 사진에서 자를 때 비율을 맞춘다.
 * 이미 잘라 둔 그림은 따로 저장되어 있어 영향이 없다. 줄이지 못하면 원본을 그대로 둔다(스킵 + 로그).
 */
@Service
public class OriginalShrinker {

    private static final Logger log = LoggerFactory.getLogger(OriginalShrinker.class);
    static final int LONG_SIDE = 2000;
    static final Duration WAIT = Duration.ofDays(1);
    static final float JPEG_QUALITY = 0.85f;

    private final SourceImageRepository images;
    private final ProblemRepository problems;
    private final ImageStorage storage;

    public OriginalShrinker(SourceImageRepository images, ProblemRepository problems, ImageStorage storage) {
        this.images = images;
        this.problems = problems;
        this.storage = storage;
    }

    /** @return 줄인 사진 수 */
    @Transactional
    public int shrink(LocalDateTime now) {
        int count = 0;
        for (SourceImage image : images.findBySplitConfirmedTrueAndDownscaledFalse()) {
            if (!ready(image, now)) {
                continue;
            }
            try {
                resize(storage.resolve(image.getFilePath()));
                image.markDownscaled();
                count++;
            } catch (IOException | RuntimeException e) {
                log.warn("원본 사진을 줄이지 못해 그대로 둡니다(사진 {}): {}", image.getId(), e.getMessage());
            }
        }
        if (count > 0) {
            log.info("검수를 마친 원본 사진 {}장을 긴 변 {}px로 줄였습니다", count, LONG_SIDE);
        }
        return count;
    }

    /** 이 사진의 (휴지통이 아닌) 문제가 모두 완료이고, 마지막 수정이 하루 전이다 */
    private boolean ready(SourceImage image, LocalDateTime now) {
        List<Problem> list = problems.findByRegionImage(image.getId()).stream().filter(p -> p.getDeletedAt() == null).toList();
        if (list.stream().anyMatch(p -> p.getReviewStatus() != ReviewStatus.DONE)) {
            return false;
        }
        return list.stream().allMatch(p -> p.getUpdatedAt() == null || p.getUpdatedAt().plus(WAIT).isBefore(now));
    }

    /** 긴 변이 2000px보다 크면 줄여 같은 자리에 쓴다(JPG는 품질 85%) */
    static void resize(Path file) throws IOException {
        BufferedImage src = ImageIO.read(file.toFile());
        if (src == null) {
            throw new IOException("사진을 읽을 수 없습니다: " + file.getFileName());
        }
        int longSide = Math.max(src.getWidth(), src.getHeight());
        if (longSide <= LONG_SIDE) {
            return;
        }
        double scale = (double) LONG_SIDE / longSide;
        int w = (int) Math.round(src.getWidth() * scale);
        int h = (int) Math.round(src.getHeight() * scale);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();

        // 다 쓴 뒤 바꿔 넣는다(쓰다 실패해도 원본이 남게)
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        String name = file.getFileName().toString().toLowerCase();
        if (name.endsWith(".png")) {
            ImageIO.write(out, "png", tmp.toFile());
        } else {
            writeJpeg(out, tmp);
        }
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static void writeJpeg(BufferedImage image, Path target) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        ImageWriter writer = writers.next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(JPEG_QUALITY);
        try (OutputStream os = Files.newOutputStream(target); ImageOutputStream ios = ImageIO.createImageOutputStream(os)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }
}
