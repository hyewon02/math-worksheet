package com.mathworksheet.book.service;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.mathworksheet.book.domain.BookFile;
import com.mathworksheet.book.domain.PdfConversion;
import com.mathworksheet.book.repository.PdfConversionRepository;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.pdf.PageInputs;

/** 책 파일의 저장 위치와, 저장된 변환 원문(pdf_conversion) + 글자 층으로 만든 나누기 입력 */
@Component
public class BookPages {

    private final PdfConversionRepository conversions;
    private final AppPaths paths;

    public BookPages(PdfConversionRepository conversions, AppPaths paths) {
        this.conversions = conversions;
        this.paths = paths;
    }

    public Path pdf(BookFile file) {
        return paths.books().resolve(file.getFilePath());
    }

    /** 파일 안 쪽 from~to 중 변환 원문이 있는 쪽 */
    public PageInputs.Loaded load(BookFile file, int from, int to) {
        Map<Integer, String> raw = new LinkedHashMap<>();
        for (PdfConversion c : conversions.findByBookFileIdOrderByFilePageAsc(file.getId())) {
            if (c.getFilePage() >= from && c.getFilePage() <= to) {
                raw.put(c.getFilePage(), c.getLinesJson());
            }
        }
        return PageInputs.build(pdf(file), raw);
    }
}
