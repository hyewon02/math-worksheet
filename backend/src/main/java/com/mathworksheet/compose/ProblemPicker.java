package com.mathworksheet.compose;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

import com.mathworksheet.problem.domain.ProblemType;

/**
 * 시험지 문제 고르기 규칙(설계서 5장 B "문제 자동 선택"·"다른 문제로 바꾸기"). DB를 모르는 순수 규칙이라 테스트로 고정한다.
 * 후보(범위 안, 제외·단순 문제가 아닌 원본 문제)는 호출하는 쪽이 만든다. 같은 seed면 같은 결과다.
 */
public final class ProblemPicker {

    static final List<String> LEVELS = List.of("하", "중", "상");

    private ProblemPicker() {
    }

    /**
     * @param smallUnitId 표준 소단원(분류가 없으면 null)
     * @param unitOrder   표준 단원 순서(시험지 순서). 분류가 없으면 책 단원의 표준 중단원 순서
     * @param typeId      유형(없으면 null)
     * @param check       확인 필요(정답 없음 포함): 후순위
     * @param bookOrder   같은 자리일 때 책 안 순서(쪽·번호)
     */
    public record Candidate(long id, long bookId, Long smallUnitId, int unitOrder, Long typeId, boolean representativeType,
                            String difficulty, ProblemType type, boolean check, Long groupId, int bookOrder) {

        String level() {
            // 난이도가 없으면(AI 처리 실패 등) 중으로 본다
            return difficulty != null && LEVELS.contains(difficulty) ? difficulty : "중";
        }

        boolean essay() {
            return type == ProblemType.ESSAY;
        }
    }

    /**
     * @param count            문항 수(공통 지문 묶음은 하위 문제를 모두 센다)
     * @param difficultyCounts 하·중·상 개수(없으면 null)
     * @param bookCounts       책별 문항 수(없으면 null)
     * @param spreadTypes      유형 지정이 없을 때: 대표 유형마다 1문제씩 먼저
     */
    public record Options(int count, Map<String, Integer> difficultyCounts, Map<Long, Integer> bookCounts, boolean spreadTypes) {
    }

    public record Picked(List<Long> ids, List<String> warnings) {
    }

    /** 자동 선택 */
    public static Picked pick(List<Candidate> pool, Options o, long seed) {
        State s = new State(pool, o, seed);
        if (o.spreadTypes()) {
            s.spreadRepresentativeTypes();
        }
        s.fill();
        return new Picked(order(s.selected), s.warnings);
    }

    /** 단원 전체: 후보 전부를 시험지 순서로 */
    public static List<Long> all(List<Candidate> pool) {
        return order(pool);
    }

    /** 바꾼 결과. note: 조건을 풀어서 찾았으면 어떤 조건을 풀었는지 */
    public record Swapped(Long id, String note) {
    }

    /**
     * 다른 문제로 바꾸기: 같은 단원·유형·난이도·형식에서 아직 시험지에 없는 문제. 없으면 조건을 하나씩 푼다.
     *
     * @param inSheet 지금 시험지에 있는 문제(바꿀 문제 포함)
     */
    public static Swapped swap(List<Candidate> pool, Candidate current, Collection<Long> inSheet, long seed) {
        List<Candidate> free = new ArrayList<>(pool.stream().filter(c -> !inSheet.contains(c.id()) && c.groupId() == null).toList());
        java.util.Collections.shuffle(free, new Random(seed));
        free.sort(Comparator.comparing(Candidate::check));
        record Step(String note, Predicate<Candidate> match) {
        }
        List<Step> steps = List.of(
                new Step(null, c -> Objects.equals(c.smallUnitId(), current.smallUnitId()) && Objects.equals(c.typeId(), current.typeId())
                        && c.level().equals(current.level()) && c.type() == current.type()),
                new Step("난이도가 다른 문제", c -> Objects.equals(c.smallUnitId(), current.smallUnitId())
                        && Objects.equals(c.typeId(), current.typeId()) && c.type() == current.type()),
                new Step("유형이 다른 문제", c -> Objects.equals(c.smallUnitId(), current.smallUnitId()) && c.type() == current.type()),
                new Step("형식이 다른 문제", c -> Objects.equals(c.smallUnitId(), current.smallUnitId())),
                new Step("단원이 다른 문제", c -> true));
        for (Step step : steps) {
            for (Candidate c : free) {
                if (step.match().test(c)) {
                    return new Swapped(c.id(), step.note() == null ? null : "같은 조건의 문제가 없어 " + step.note() + "로 바꿨습니다.");
                }
            }
        }
        return new Swapped(null, "바꿀 문제가 없습니다.");
    }

    /** 순서: 표준 단원 순, 같은 단원 안에서는 하 → 중 → 상, 서술형은 맨 끝(설계서 5장 B 7). 공통 지문 묶음은 붙여 둔다 */
    static List<Long> order(Collection<Candidate> list) {
        Comparator<Candidate> byPlace = Comparator.comparing(Candidate::essay)
                .thenComparingInt(Candidate::unitOrder)
                .thenComparingInt(c -> LEVELS.indexOf(c.level()))
                .thenComparingLong(Candidate::bookId)
                .thenComparingInt(Candidate::bookOrder);
        // 묶음은 첫 문제 자리에 모은다
        Map<Long, Candidate> groupHead = new HashMap<>();
        list.stream().filter(c -> c.groupId() != null).sorted(byPlace)
                .forEach(c -> groupHead.putIfAbsent(c.groupId(), c));
        Comparator<Candidate> full = Comparator.<Candidate, Candidate>comparing(c -> c.groupId() == null ? c : groupHead.get(c.groupId()), byPlace)
                .thenComparingLong(Candidate::bookId)
                .thenComparingInt(Candidate::bookOrder);
        return list.stream().sorted(full).map(Candidate::id).toList();
    }

    private static final class State {
        final List<Candidate> pool;
        final Options o;
        final Random random;
        final Set<Candidate> selected = new LinkedHashSet<>();
        final List<String> warnings = new ArrayList<>();
        final Map<String, Integer> levelNeed;
        final Map<Long, Integer> bookNeed;

        State(List<Candidate> pool, Options o, long seed) {
            this.o = o;
            this.random = new Random(seed);
            List<Candidate> shuffled = new ArrayList<>(pool);
            java.util.Collections.shuffle(shuffled, random);
            this.pool = shuffled;
            this.levelNeed = o.difficultyCounts() == null ? null : new LinkedHashMap<>(o.difficultyCounts());
            this.bookNeed = o.bookCounts() == null ? null : new HashMap<>(o.bookCounts());
            if (levelNeed != null) {
                int sum = levelNeed.values().stream().mapToInt(Integer::intValue).sum();
                if (sum != o.count()) {
                    warnings.add("난이도별 개수의 합(" + sum + ")이 문항 수(" + o.count() + ")와 다릅니다. 문항 수에 맞춥니다.");
                }
            }
        }

        int left() {
            return o.count() - selected.size();
        }

        /** 단원마다 대표 유형별로 1문제씩. 대표 유형이 문항 수보다 많으면 일부만 */
        void spreadRepresentativeTypes() {
            Map<Long, List<Candidate>> byType = new LinkedHashMap<>();
            pool.stream().filter(c -> c.representativeType() && c.typeId() != null)
                    .sorted(Comparator.comparingInt(Candidate::unitOrder))
                    .forEach(c -> byType.computeIfAbsent(c.typeId(), k -> new ArrayList<>()).add(c));
            List<Long> types = new ArrayList<>(byType.keySet());
            if (types.size() > o.count()) {
                warnings.add("대표 유형이 " + types.size() + "개로 문항 수(" + o.count() + ")보다 많아 일부 유형은 빠졌습니다.");
                java.util.Collections.shuffle(types, random);
            }
            for (Long type : types) {
                if (left() <= 0) {
                    break;
                }
                best(byType.get(type)).ifPresent(c -> {
                    if (take(c) && levelNeed != null) {
                        levelNeed.merge(c.level(), -1, Integer::sum);
                    }
                });
            }
        }

        /** 남은 자리: 난이도 개수를 맞추고(모자라면 인접 난이도), 책별 개수를 맞춘다 */
        void fill() {
            Set<String> shortWarned = new LinkedHashSet<>();
            while (left() > 0) {
                List<Candidate> free = pool.stream().filter(c -> !selected.contains(c)).toList();
                if (free.isEmpty()) {
                    warnings.add("후보가 " + selected.size() + "문제뿐이라 문항 수(" + o.count() + ")를 채우지 못했습니다.");
                    return;
                }
                List<Candidate> choices = free;
                if (levelNeed != null) {
                    String level = levelNeed.entrySet().stream().filter(e -> e.getValue() > 0)
                            .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
                    if (level != null) {
                        choices = nearest(free, level);
                        if (!choices.getFirst().level().equals(level) && shortWarned.add(level)) {
                            warnings.add("난이도 " + level + " 문제가 모자라 " + choices.getFirst().level() + " 문제로 채웠습니다.");
                        }
                        levelNeed.merge(level, -1, Integer::sum);
                    }
                }
                java.util.Optional<Candidate> c = best(choices);
                if (c.isEmpty()) {
                    return;
                }
                take(c.get());
            }
        }

        /** 그 난이도 후보, 없으면 인접 난이도(하·상 → 중, 중 → 하 → 상) */
        List<Candidate> nearest(List<Candidate> free, String level) {
            List<String> order = switch (level) {
                case "하" -> List.of("하", "중", "상");
                case "상" -> List.of("상", "중", "하");
                default -> List.of("중", "하", "상");
            };
            for (String l : order) {
                List<Candidate> at = free.stream().filter(c -> c.level().equals(l)).toList();
                if (!at.isEmpty()) {
                    return at;
                }
            }
            return free;
        }

        /** 책별 개수가 남은 책 → 개수가 남은 난이도 → 정상(확인 필요가 아닌) 문제 → 섞인 순서. 묶음이 남은 자리보다 크면 뺀다 */
        java.util.Optional<Candidate> best(List<Candidate> list) {
            return list.stream().filter(c -> !selected.contains(c) && size(c) <= left())
                    .min(Comparator.<Candidate>comparingInt(c -> bookNeed == null || bookNeed.getOrDefault(c.bookId(), 0) > 0 ? 0 : 1)
                            .thenComparingInt(c -> levelNeed == null || levelNeed.getOrDefault(c.level(), 0) > 0 ? 0 : 1)
                            .thenComparing(Candidate::check));
        }

        int size(Candidate c) {
            return c.groupId() == null ? 1 : (int) pool.stream().filter(x -> c.groupId().equals(x.groupId())).count();
        }

        /** 묶음이면 하위 문제를 함께 넣는다. 넣었으면 true */
        boolean take(Candidate c) {
            List<Candidate> members = c.groupId() == null ? List.of(c)
                    : pool.stream().filter(x -> c.groupId().equals(x.groupId())).toList();
            if (members.size() > left()) {
                return false;
            }
            for (Candidate m : members) {
                if (selected.add(m) && bookNeed != null) {
                    bookNeed.merge(m.bookId(), -1, Integer::sum);
                }
            }
            return true;
        }
    }
}
