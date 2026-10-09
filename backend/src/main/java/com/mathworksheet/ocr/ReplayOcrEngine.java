package com.mathworksheet.ocr;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 개발용 OCR 엔진. 1단계에서 저장해 둔 Mathpix 원문({@code output/ocr-eval/cache/{sha256}.json})을 사진 지문으로 찾아 돌려준다.
 * 같은 사진을 다시 호출하지 않고(요금 0) 앱 전체 흐름을 실제 응답으로 돌려 보기 위한 것이다. 배포본에서는 쓰지 않는다.
 */
public class ReplayOcrEngine implements OcrEngine {

    private final Path dir;

    public ReplayOcrEngine(Path dir) {
        this.dir = dir;
    }

    @Override
    public String name() {
        return "mathpix";
    }

    @Override
    public boolean billable() {
        return false;
    }

    @Override
    public OcrResponse recognize(Path image) {
        Path saved = dir.resolve(sha256(image) + ".json");
        if (!Files.exists(saved)) {
            throw new OcrException("저장된 OCR 원문이 없는 사진입니다(개발용 재생 엔진): " + image.getFileName(), false, null);
        }
        try {
            return MathpixOcrEngine.parse(200, Files.readString(saved, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String sha256(Path file) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
