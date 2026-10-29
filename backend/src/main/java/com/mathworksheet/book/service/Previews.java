package com.mathworksheet.book.service;

/** 화면용 첫머리 자르기: 수식(\( … \)) 한가운데서 자르지 않는다. 저장 글자는 바꾸지 않는다 */
public final class Previews {

    private Previews() {
    }

    public static String cut(String body, int max) {
        String one = body.replaceAll("\\s+", " ").strip();
        if (one.length() <= max) {
            return one;
        }
        int cut = max;
        int open = one.lastIndexOf("\\(", cut);
        int close = one.lastIndexOf("\\)", cut);
        if (open > close) {
            // 수식이 열린 채로 잘리면 수식 앞에서 자른다(수식 하나가 아주 길면 그 끝까지)
            int end = one.indexOf("\\)", open);
            cut = open > 0 ? open : end < 0 ? one.length() : end + 2;
        }
        return one.substring(0, cut).strip() + "…";
    }
}
