package com.mathworksheet.split.service;

import java.util.List;

import com.mathworksheet.split.Box;
import com.mathworksheet.split.SplitDraftContent;
import com.mathworksheet.split.SplitDraftContent.Kind;
import com.mathworksheet.split.SplitDraftContent.Region;

import jakarta.validation.constraints.NotNull;

/** 문제 나누기 API의 요청·응답 */
public final class SplitDtos {

    private SplitDtos() {
    }

    /**
     * 글자 줄 하나(사진 위에 그리기용).
     *
     * @param itemKeys 이 줄이 들어간 항목. 비어 있으면 어느 문제에도 안 들어간 줄, 2개 이상이면 겹침
     */
    public record LineView(int index, String type, Box box, List<String> itemKeys) {
    }

    /**
     * @param figures   그림 추천 영역(설계서 9장)
     * @param unread    Mathpix가 글자를 못 읽은 영역(빗금)
     * @param uncovered 어느 문제에도 들어가지 않은 글자 줄 수
     * @param overlaps  두 문제 이상에 들어간 줄 수
     */
    public record ImageSplit(Long id, String name, String url, Integer width, Integer height, String ocrStatus,
                             boolean confirmed, List<LineView> lines, List<Box> figures, List<Box> unread,
                             int uncovered, int overlaps, List<String> warnings) {
    }

    /**
     * @param preview 이 영역으로 자르면 나오는 본문 앞부분
     * @param warnings "번호 확인"(번호가 이어지지 않음), 앞 사진에서 이어진 내용, 글자 없음
     */
    public record ItemView(String key, Kind kind, String number, String groupKey, List<Region> regions,
                           String preview, int lineCount, List<String> warnings) {
    }

    public record SplitView(Long batchId, long version, String textbook, String grade, List<ImageSplit> images,
                            List<ItemView> items) {
    }

    public record SaveRequest(@NotNull(message = "version이 필요합니다.") Long version,
                              @NotNull(message = "나누기 내용이 필요합니다.") SplitDraftContent draft) {
    }

    /**
     * @param imageIds        확정할 사진. 다른 사진과 합친 문제가 있으면 그 사진도 함께 넣어야 한다
     * @param ignoreUncovered 어느 문제에도 들어가지 않은 줄(머리말, 풀이 등)이 있어도 확정
     */
    public record ConfirmRequest(@NotNull(message = "version이 필요합니다.") Long version,
                                 @NotNull(message = "확정할 사진을 골라 주세요.") List<Long> imageIds,
                                 boolean ignoreUncovered) {
    }

    public record ConfirmResult(List<Long> problemIds, SplitView split) {
    }
}
