package com.mathworksheet.split;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mathworksheet.split.OcrPage.Line;
import com.mathworksheet.split.ProblemSplitter.Kind;
import com.mathworksheet.split.ProblemSplitter.Segment;
import com.mathworksheet.split.SplitDraftContent.Item;
import com.mathworksheet.split.SplitDraftContent.Region;

/**
 * 나누기 추천을 사진 영역으로 바꾼다(설계서 5장 3단계). 선생님은 이 영역을 옮기고 더하고 지워 확정한다.
 * <ul>
 *   <li>문제 영역 = 그 문제 줄들을 감싸는 사각형. 줄이 위로 되돌아가면(2단 쪽의 오른쪽 단) 사각형을 새로 만든다</li>
 *   <li>그림(diagram·chart)은 줄 순서와 상관없이 가장 가까운 문제 영역에 붙인다</li>
 *   <li>첫 번호 앞 줄(앞 사진에서 이어진 문제일 수 있음)은 번호 없는 항목으로 둔다. 번호가 하나도 없으면 사진 전체가 1문제</li>
 *   <li>예제는 문제가 아니므로 항목을 만들지 않는다</li>
 * </ul>
 */
public final class RegionProposer {

    /** 다음 줄 위쪽이 이만큼 이상 올라가면 다른 단으로 본다(픽셀) */
    static final int COLUMN_JUMP = 15;
    static final int MARGIN = 6;

    private static final Pattern RANGE = Pattern.compile("\\[(\\d+)~(\\d+)]");

    private final ProblemSplitter splitter = new ProblemSplitter();

    public List<Item> propose(Long imageId, OcrPage page, Supplier<String> keys) {
        ProblemSplitter.Split split = splitter.split(page.json());
        List<Line> lines = page.lines();

        record Draft(Item item, List<Box> boxes) {
        }
        List<Draft> drafts = new ArrayList<>();
        String currentGroup = null;
        int groupLast = -1;
        for (Segment s : split.segments()) {
            if (s.kind() == Kind.EXAMPLE) {
                currentGroup = null;
                continue;
            }
            List<Box> boxes = runs(lines.subList(s.firstLine(), s.lastLine() + 1));
            if (boxes.isEmpty()) {
                continue;
            }
            String key = keys.get();
            if (s.kind() == Kind.GROUP) {
                Matcher m = RANGE.matcher(s.label());
                currentGroup = key;
                groupLast = m.matches() ? Integer.parseInt(m.group(2)) : -1;
                drafts.add(new Draft(new Item(key, SplitDraftContent.Kind.STEM, s.label(), null, List.of()), boxes));
                continue;
            }
            String group = null;
            if (currentGroup != null && inGroup(number(s.label()), groupLast)) {
                group = currentGroup;
            } else {
                currentGroup = null;
            }
            drafts.add(new Draft(new Item(key, SplitDraftContent.Kind.PROBLEM, number(s.label()), group, List.of()), boxes));
        }

        // 첫 번호 앞 줄 중 어느 영역에도 들어가지 않은 것
        int leadingEnd = split.segments().isEmpty() ? lines.size() : split.segments().get(0).firstLine();
        List<Line> leading = lines.subList(0, leadingEnd).stream()
                .filter(Line::isContent)
                .filter(l -> drafts.stream().noneMatch(d -> d.boxes().stream().anyMatch(b -> b.containsCenterOf(l.box()))))
                .toList();
        if (!leading.isEmpty()) {
            drafts.add(0, new Draft(new Item(keys.get(), SplitDraftContent.Kind.PROBLEM, null, null, List.of()), runs(leading)));
        }

        // 그림은 가장 가까운 문제에(공통 지문 포함)
        for (Line l : lines) {
            if (!l.isFigure() || drafts.isEmpty()) {
                continue;
            }
            Draft nearest = drafts.get(0);
            long best = Long.MAX_VALUE;
            for (Draft d : drafts) {
                for (Box b : d.boxes()) {
                    long dist = distance(b, l.box());
                    if (dist < best) {
                        best = dist;
                        nearest = d;
                    }
                }
            }
            if (nearest.boxes().stream().noneMatch(b -> contains(b, l.box()))) {
                nearest.boxes().add(l.box());
            }
        }

        return drafts.stream().map(d -> new Item(d.item().key(), d.item().kind(), d.item().number(), d.item().groupKey(),
                d.boxes().stream().map(b -> Region.of(imageId, b.padded(MARGIN, page.width(), page.height()))).toList()))
                .toList();
    }

    /** 문제 줄들을 단마다 사각형 하나로 묶는다 */
    static List<Box> runs(List<Line> lines) {
        List<Box> boxes = new ArrayList<>();
        Box current = null;
        int lastTop = Integer.MIN_VALUE;
        for (Line l : lines) {
            if (!l.isContent()) {
                continue;
            }
            Box b = l.box();
            if (current != null && b.y() < lastTop - COLUMN_JUMP) {
                boxes.add(current);
                current = null;
            }
            current = current == null ? b : current.union(b);
            lastTop = b.y();
        }
        if (current != null) {
            boxes.add(current);
        }
        return boxes;
    }

    /** 원번호 칸에는 숫자만: "문제 4" → "4" */
    static String number(String label) {
        return label.startsWith("문제 ") ? label.substring(3) : label;
    }

    private static boolean inGroup(String number, int groupLast) {
        try {
            return groupLast < 0 || Integer.parseInt(number) <= groupLast;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean contains(Box outer, Box inner) {
        return inner.x() >= outer.x() && inner.y() >= outer.y() && inner.right() <= outer.right()
                && inner.bottom() <= outer.bottom();
    }

    /** 두 사각형 사이 거리의 제곱(겹치면 0) */
    private static long distance(Box a, Box b) {
        long dx = Math.max(0, Math.max(a.x() - b.right(), b.x() - a.right()));
        long dy = Math.max(0, Math.max(a.y() - b.bottom(), b.y() - a.bottom()));
        return dx * dx + dy * dy;
    }
}
