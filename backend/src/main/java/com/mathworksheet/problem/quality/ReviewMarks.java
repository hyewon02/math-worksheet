package com.mathworksheet.problem.quality;

import java.util.ArrayList;
import java.util.List;

/**
 * 글자 인식이 의심스러운 곳 찾기(v1 검수 화면 강조, v2에서는 "확인 필요" 판정에 재사용 — 설계서 5장 확인 필요 기준).
 * 본문은 고치지 않고 사람이 찾게 돕는다.
 * 아래 두 가지는 Mathpix 신뢰도가 0.99 이상으로 나와 신뢰도 밑줄로는 잡히지 않는다.
 * <ul>
 *   <li>한글 자모가 쪼개진 곳("ㄴㅁㄹㅇㅢ" = "ㄴㅁㄹ의"): 호환 자모가 이어진 구간에 모음이 하나라도 있으면.
 *       자음만 이어진 "ㄱㄴㄷ"은 도형 꼭짓점 이름이라 표시하지 않는다</li>
 *   <li>첫가끝 자모(U+1100~11FF): "ㄱ"과 겉보기는 같지만 다른 문자 코드라 검색·정렬이 어긋난다</li>
 * </ul>
 */
public final class ReviewMarks {

    private ReviewMarks() {
    }

    public enum Reason {
        /** 한글 자모가 쪼개짐 */
        SPLIT_JAMO,
        /** 겉보기는 같지만 다른 문자 코드(첫가끝 자모) */
        CONJOINING_JAMO
    }

    /** [start, end) 글자 위치(UTF-16) */
    public record Mark(int start, int end, Reason reason) {
    }

    public static List<Mark> find(String text) {
        List<Mark> marks = new ArrayList<>();
        if (text == null) {
            return marks;
        }
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (isCompatibilityJamo(c)) {
                int end = i;
                boolean vowel = false;
                while (end < text.length() && isCompatibilityJamo(text.charAt(end))) {
                    vowel |= isCompatibilityVowel(text.charAt(end));
                    end++;
                }
                if (vowel) {
                    marks.add(new Mark(i, end, Reason.SPLIT_JAMO));
                }
                i = end;
            } else if (isConjoiningJamo(c)) {
                int end = i;
                while (end < text.length() && isConjoiningJamo(text.charAt(end))) {
                    end++;
                }
                marks.add(new Mark(i, end, Reason.CONJOINING_JAMO));
                i = end;
            } else {
                i++;
            }
        }
        return marks;
    }

    /** ㄱ(U+3131) ~ ㅣ(U+3163) */
    static boolean isCompatibilityJamo(char c) {
        return c >= 'ㄱ' && c <= 'ㅣ';
    }

    /** ㅏ(U+314F) ~ ㅣ(U+3163) */
    static boolean isCompatibilityVowel(char c) {
        return c >= 'ㅏ' && c <= 'ㅣ';
    }

    static boolean isConjoiningJamo(char c) {
        return c >= 'ᄀ' && c <= 'ᇿ';
    }
}
