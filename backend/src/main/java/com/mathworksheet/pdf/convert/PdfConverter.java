package com.mathworksheet.pdf.convert;

import java.nio.file.Path;
import java.util.Map;
import java.util.SortedSet;

/**
 * PDF의 지정한 쪽을 글자·수식·줄 좌표로 바꾼다(설계서 4장). 지금 구현은 Mathpix v3/pdf 하나다.
 * 결과는 손대지 않은 원문이다(CLAUDE.md 절대 원칙 1).
 */
public interface PdfConverter {

    /**
     * @param pages 변환할 쪽(1부터)
     * @return 변환 결과. {@link Result#pages()}는 쪽 → Mathpix lines.json의 쪽 객체(JSON 원문)
     */
    Result convert(Path pdf, SortedSet<Integer> pages);

    /** 돈이 드는 실제 변환인지(재생은 false). 사용 요금 기록에 쓴다 */
    default boolean billed() {
        return true;
    }

    /**
     * @param mmd       Mathpix Markdown 원문(참고용. 그림 링크가 들어 있어 앱 데이터로는 쓰지 않는다)
     * @param status    마지막 상태 응답 원문
     * @param requested Mathpix가 처리했다고 알린 쪽 수(num_pages)
     */
    record Result(Map<Integer, String> pages, String mmd, String status, int requested) {
    }
}
