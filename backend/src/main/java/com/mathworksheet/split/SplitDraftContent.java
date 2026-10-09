package com.mathworksheet.split;

import java.util.List;

/**
 * 확정 전 나누기 결과(업로드 묶음 하나). 화면이 고친 결과를 통째로 보내 저장한다.
 *
 * @param items 문제·공통 지문 영역. 사진 순서, 사진 안에서는 위에서 아래 순서
 */
public record SplitDraftContent(List<Item> items) {

    public SplitDraftContent {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public enum Kind {
        /** 문제 하나 */
        PROBLEM,
        /** 묶음 문제의 공통 지문([3~4]). 하위 문제는 groupKey로 가리킨다 */
        STEM
    }

    /**
     * @param key      화면과 주고받는 구분자(묶음 연결에 쓴다)
     * @param number   원번호(사진에 적힌 그대로, 예: "04"). 묶음은 "[3~4]". 모르면 null
     * @param groupKey 묶음 하위 문제면 공통 지문 항목의 key
     * @param regions  사진 영역. 두 장에 걸치면(합치기) 여러 사진의 영역을 순서대로
     */
    public record Item(String key, Kind kind, String number, String groupKey, List<Region> regions) {

        public Item {
            regions = regions == null ? List.of() : List.copyOf(regions);
        }
    }

    public record Region(Long imageId, int x, int y, int width, int height) {

        public Box box() {
            return new Box(x, y, width, height);
        }

        public static Region of(Long imageId, Box b) {
            return new Region(imageId, b.x(), b.y(), b.width(), b.height());
        }
    }
}
