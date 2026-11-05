package com.mathworksheet.problem.quality;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.mathworksheet.pdf.inspect.PageText;
import com.mathworksheet.pdf.inspect.TextLine;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.PdfProblemSplitter;

/**
 * 표시 보정(설계서 8장, 절대 원칙 1의 예외): 저장 본문은 그대로 두고, Word·화면에 보일 때만 적용할 자리를 찾는다. AI를 쓰지 않는다.
 * <ul>
 *   <li>빈칸: Mathpix는 네모 칸을 글자로 주지 않고 {@code form_field} 좌표로 준다. 같은 줄의 앞(없으면 뒤) 글자 옆에 □를 넣는다</li>
 *   <li>낱말 중간 공백: Mathpix가 줄바꿈 자리에 넣은 공백 중, 양쪽이 한글이고 PDF 글자 층의 그 줄 끝에 공백 글자가 없는 것만 뺀다.
 *       진짜 띄어쓰기에서 줄이 바뀌면 글자 층에 공백이 남는다(샘플 책 측정). 글자 층이 맞지 않으면 근거가 없으므로 그대로 둔다</li>
 * </ul>
 * 본문은 읽기만 한다. 줄 글자가 본문에 꼭 한 번 나올 때만 자리를 정한다.
 */
public final class DisplayEdits {

    /**
     * @param at     저장 본문 안 위치
     * @param delete 지울 글자 수(공백 하나 또는 0)
     * @param insert 넣을 글자(□ 또는 빈 글자)
     */
    public record Edit(int at, int delete, String insert) {
    }

    private static final String BOX = "□";
    private static final java.util.regex.Pattern BLANK_PROBLEM = java.util.regex.Pattern.compile("안에\\s*알맞은|써넣으시오|빈칸");
    /** 글자 층 줄의 오른쪽 끝과 Mathpix 줄의 오른쪽 끝 차이 허용(pt) */
    private static final double RIGHT_EDGE_PT = 12;
    /** 빈칸과 옆 글자 사이 겹침 허용(Mathpix px) */
    private static final int BOX_OVERLAP_PX = 12;

    private DisplayEdits() {
    }

    public static List<Edit> compute(String body, List<PdfProblemSplitter.PageInput> pages) {
        List<Edit> out = new ArrayList<>();
        for (PdfProblemSplitter.PageInput page : pages) {
            out.addAll(spaces(body, page.mathpix(), page.text()));
            // Mathpix는 빈칸이 아닌 곳에도 box를 표시한다(샘플 측정: "다음 □ 그림에서"). 빈칸을 채우라는 문제에만 넣는다
            if (BLANK_PROBLEM.matcher(body).find()) {
                out.addAll(boxes(body, page.mathpix()));
            }
        }
        out.sort(Comparator.comparingInt(Edit::at));
        List<Edit> distinct = new ArrayList<>();
        for (Edit e : out) {
            if (distinct.isEmpty() || !distinct.getLast().equals(e)) {
                distinct.add(e);
            }
        }
        return onlyAllowed(body, apply(body, distinct)) ? distinct : List.of();
    }

    /** 본문에 편집을 적용한 글자. 뒤에서부터 적용해 앞 자리가 밀리지 않게 한다 */
    public static String apply(String body, List<Edit> edits) {
        StringBuilder s = new StringBuilder(body);
        List<Edit> reversed = new ArrayList<>(edits);
        reversed.sort(Comparator.comparingInt(Edit::at).reversed());
        for (Edit e : reversed) {
            if (e.at() < 0 || e.at() + e.delete() > s.length()) {
                return body;
            }
            s.replace(e.at(), e.at() + e.delete(), e.insert());
        }
        return s.toString();
    }

    /** 보정 범위 검사: □와 공백을 빼면 저장 본문과 글자가 같아야 한다 */
    public static boolean onlyAllowed(String body, String shown) {
        return squash(body).equals(squash(shown));
    }

    private static String squash(String s) {
        return s.replace(BOX, "").replaceAll("\\s", "");
    }

    static List<Edit> spaces(String body, MathpixPage page, PageText text) {
        List<Edit> out = new ArrayList<>();
        if (text == null || page.width() == 0) {
            return out;
        }
        List<Line> lines = page.lines();
        for (int i = 0; i + 1 < lines.size(); i++) {
            Line a = lines.get(i);
            Line b = lines.get(i + 1);
            if (!"continues_line_space".equals(b.subtype()) || a.text() == null || b.text() == null) {
                continue;
            }
            String left = a.text().strip();
            String right = b.text().strip();
            if (left.isEmpty() || right.isEmpty() || !hangul(left.charAt(left.length() - 1)) || !hangul(right.charAt(0))) {
                continue;
            }
            int at = once(body, left + " " + right);
            // 줄이 실제로 아래로 넘어간 자리만(같은 줄에 나란한 칸은 줄바꿈이 아니다)
            boolean wrapped = b.region().y() >= a.region().y() + a.region().height() / 2;
            if (at >= 0 && wrapped && joinedInLayer(a, left, page, text)) {
                out.add(new Edit(at + left.length(), 1, ""));
            }
        }
        return out;
    }

    /** 이 줄의 끝과 같은 자리의 글자 층 줄이 같은 글자로 끝나고 뒤에 공백 글자가 없는가 */
    private static boolean joinedInLayer(Line a, String left, MathpixPage page, PageText text) {
        double s = text.width() / page.width();
        Region r = a.region();
        double right = (r.x() + r.width()) * s;
        TextLine match = null;
        for (TextLine t : text.lines()) {
            if (t.y() < (r.y() + r.height()) * s && t.bottom() > r.y() * s && Math.abs(t.right() - right) <= RIGHT_EDGE_PT) {
                match = t;
                break;
            }
        }
        if (match == null || match.text().isEmpty()) {
            return false;
        }
        return !match.trailingSpace() && match.text().charAt(match.text().length() - 1) == left.charAt(left.length() - 1);
    }

    static List<Edit> boxes(String body, MathpixPage page) {
        List<Edit> out = new ArrayList<>();
        Map<String, Line> byId = page.byId();
        for (Line box : page.lines()) {
            if (!box.is("form_field") || !"box".equals(box.subtype())) {
                continue;
            }
            Line left = null;
            Line right = null;
            for (Line l : page.lines()) {
                if (l == box || l.text() == null || l.text().isBlank() || !sameRow(box, l) || l.is("form_field")
                        || !l.is("text") && !l.is("list_item")) {
                    continue;
                }
                if (l.region().x() + l.region().width() <= box.region().x() + BOX_OVERLAP_PX
                        && (left == null || l.region().x() > left.region().x())) {
                    left = l;
                }
                if (l.region().x() >= box.region().x() + box.region().width() - BOX_OVERLAP_PX
                        && (right == null || l.region().x() < right.region().x())) {
                    right = l;
                }
            }
            int at = left == null ? -1 : once(body, left.text().strip());
            if (at >= 0) {
                int end = at + left.text().strip().length();
                if (!insideMath(body, end)) {
                    out.add(new Edit(end, 0, end > 0 && hangul(body.charAt(end - 1)) ? " " + BOX : BOX));
                }
                continue;
            }
            at = right == null ? -1 : once(body, right.text().strip());
            if (at >= 0 && !insideMath(body, at)) {
                out.add(new Edit(at, 0, BOX));
            }
        }
        return out;
    }

    /** 이 자리가 수식 \( … \) 안인가 */
    private static boolean insideMath(String body, int at) {
        return body.lastIndexOf("\\(", at - 1) > body.lastIndexOf("\\)", at - 1);
    }

    /** 글자가 본문에 꼭 한 번 나오면 위치, 아니면 -1 */
    private static int once(String body, String part) {
        int at = body.indexOf(part);
        return at >= 0 && body.indexOf(part, at + 1) < 0 ? at : -1;
    }

    private static boolean hangul(char c) {
        return c >= '가' && c <= '힣';
    }

    private static boolean sameRow(Line a, Line b) {
        double ca = a.region().y() + a.region().height() / 2.0;
        double cb = b.region().y() + b.region().height() / 2.0;
        return Math.abs(ca - cb) <= Math.max(a.region().height(), b.region().height()) * 0.5;
    }
}
