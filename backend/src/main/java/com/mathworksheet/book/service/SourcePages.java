package com.mathworksheet.book.service;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.BookFile;
import com.mathworksheet.book.repository.BookFileRepository;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.config.AppPaths;

/**
 * 원본 쪽 보기(문제 고치기 팝업 옆, 설계서 7장): 책 PDF의 한 쪽을 화면용 그림으로 렌더링한다.
 * 한 번 만든 그림은 작업 폴더에 두고 다시 쓴다(책 파일은 바뀌지 않는다).
 */
@Component
public class SourcePages {

    /** 화면에서 글자를 읽을 만한 해상도. 인쇄용 그림(600dpi)과 따로 */
    static final float DPI = 110;

    private final BookFileRepository files;
    private final BookPages pages;
    private final Path cacheDir;

    public SourcePages(BookFileRepository files, BookPages pages, AppPaths paths) {
        this.files = files;
        this.pages = pages;
        this.cacheDir = paths.work().resolve("source-pages");
    }

    /** @param filePage 파일 안 쪽 번호(1부터) */
    @Transactional(readOnly = true)
    public Path page(Long fileId, int filePage) {
        BookFile file = files.findById(fileId).orElseThrow(() -> ApiException.notFound("책 파일을 찾을 수 없습니다."));
        Path out = cacheDir.resolve(fileId + "_p" + filePage + ".png");
        if (Files.exists(out)) {
            return out;
        }
        Path pdf = pages.pdf(file);
        if (!Files.exists(pdf)) {
            throw ApiException.notFound("책 PDF가 없습니다.");
        }
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            if (filePage < 1 || filePage > doc.getNumberOfPages()) {
                throw ApiException.notFound("그런 쪽이 없습니다.");
            }
            BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(filePage - 1, DPI, ImageType.RGB);
            Files.createDirectories(cacheDir);
            Path tmp = Files.createTempFile(cacheDir, "page", ".png");
            ImageIO.write(image, "png", tmp.toFile());
            Files.move(tmp, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException("원본 쪽을 그릴 수 없습니다", e);
        }
    }
}
