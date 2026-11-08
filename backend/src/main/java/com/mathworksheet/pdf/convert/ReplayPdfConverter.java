package com.mathworksheet.pdf.convert;

import java.nio.file.Path;
import java.util.SortedSet;

/**
 * 개발용 변환기: 저장해 둔 변환 결과(파일 해시 + 쪽)만 돌려준다. Mathpix를 부르지 않는다.
 * 저장본이 없는 쪽이 있으면 실패한다(새로 변환하지 않음).
 */
public class ReplayPdfConverter implements PdfConverter {

    private final PdfPageCache cache;

    public ReplayPdfConverter(Path cacheDir) {
        this.cache = new PdfPageCache(cacheDir);
    }

    @Override
    public boolean billed() {
        return false;
    }

    @Override
    public Result convert(Path pdf, SortedSet<Integer> pages) {
        return new Result(cache.get(pdf, pages, 0, null).pages(), "", "replay", pages.size());
    }
}
