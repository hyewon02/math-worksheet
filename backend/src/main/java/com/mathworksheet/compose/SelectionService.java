package com.mathworksheet.compose;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.SolvingType;
import com.mathworksheet.book.domain.StandardUnit;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitLevel;
import com.mathworksheet.book.repository.BookRepository;
import com.mathworksheet.book.repository.SolvingTypeRepository;
import com.mathworksheet.book.repository.StandardUnitRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.compose.ProblemPicker.Candidate;
import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.repository.ProblemRepository;

/**
 * 시험지 만들기의 문제 고르기(설계서 5장 B). 범위·후보를 DB에서 만들고 규칙은 {@link ProblemPicker}가 한다.
 * <ul>
 *   <li>범위: 기준 교과서의 고른 단원 → 표준 소단원 목록. 기준 교과서 문제는 그 단원(쪽)에 있는 것, 다른 교재 문제는 그 표준 소단원에
 *       분류된 것(분류가 없으면 단원의 표준 중단원으로)을 쓴다.</li>
 *   <li>후보: 고른 교재의 원본 문제 중 "제외"·단순 문제가 아니고 형식 조건에 맞는 것. 확인 필요·정답 없음은 후순위.</li>
 * </ul>
 */
@Service
public class SelectionService {

    /** 기준 교과서 문제가 이만큼 이상 분류된 표준 소단원만 범위로 본다(잘못 분류된 문제 하나로 범위가 넓어지지 않게) */
    static final int MIN_PROBLEMS_FOR_SCOPE = 2;

    private final ProblemRepository problems;
    private final BookRepository books;
    private final UnitRepository units;
    private final StandardUnitRepository standardUnits;
    private final SolvingTypeRepository types;

    public SelectionService(ProblemRepository problems, BookRepository books, UnitRepository units,
                            StandardUnitRepository standardUnits, SolvingTypeRepository types) {
        this.problems = problems;
        this.books = books;
        this.units = units;
        this.standardUnits = standardUnits;
        this.types = types;
    }

    @Transactional(readOnly = true)
    public ComposeDtos.SelectResult select(ComposeDtos.SelectRequest r) {
        Scope scope = scope(r);
        List<Candidate> pool = scope.candidates();
        if (r.mode() == ComposeDtos.Mode.UNIT_ALL) {
            List<String> warnings = new ArrayList<>();
            if (pool.isEmpty()) {
                warnings.add("고른 단원에 넣을 문제가 없습니다.");
            }
            return new ComposeDtos.SelectResult(ProblemPicker.all(pool), pool.size(), warnings, scope.simpleIds());
        }
        int count = r.count() == null ? 20 : r.count();
        if (count < 1 || count > 50) {
            throw ApiException.badRequest("문항 수는 1~50 사이로 입력해 주세요.");
        }
        boolean typeFilter = r.types() != null && !r.types().isEmpty() && r.types().size() < 3;
        ProblemPicker.Picked picked = ProblemPicker.pick(pool,
                new ProblemPicker.Options(count, emptyToNull(r.difficulty()), emptyToNull(r.bookCounts()), !typeFilter),
                seed(r));
        return new ComposeDtos.SelectResult(picked.ids(), pool.size(), picked.warnings(), scope.simpleIds());
    }

    /** 다른 문제로 바꾸기: 같은 범위·조건에서 */
    @Transactional(readOnly = true)
    public ProblemPicker.Swapped swap(ComposeDtos.SwapRequest r) {
        List<Candidate> pool = scope(r.scope()).candidates();
        Problem current = problems.findById(r.problemId()).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다."));
        Candidate c = pool.stream().filter(x -> x.id() == current.getId()).findFirst()
                .orElseGet(() -> candidate(current, Map.of(), Map.of(), Map.of()));
        Set<Long> inSheet = new HashSet<>(r.inSheet() == null ? List.of() : r.inSheet());
        inSheet.add(r.problemId());
        return ProblemPicker.swap(pool, c, inSheet, seed(r.scope()) + r.problemId());
    }

    /**
     * 유형 변형 연습지의 대표 문제 목록(설계서 5장 B "대표 문제"): 범위 안 유형마다 하나. 정답이 있고 확인 필요가 아닌 문제에서
     * 난이도 중 → 하 → 상, 기준 교과서 → 다른 교재 순. 나머지는 "다른 문제 보기" 후보로 준다. 대표 유형이 앞에 온다.
     */
    @Transactional(readOnly = true)
    public List<ComposeDtos.Representative> representatives(ComposeDtos.SelectRequest r) {
        Scope scope = scope(r);
        Map<Long, List<Candidate>> byType = new java.util.LinkedHashMap<>();
        scope.candidates().stream().filter(c -> c.typeId() != null)
                .sorted(java.util.Comparator.comparingInt(Candidate::unitOrder))
                .forEach(c -> byType.computeIfAbsent(c.typeId(), k -> new ArrayList<>()).add(c));
        Map<Long, SolvingType> typeById = types.findAllById(byType.keySet()).stream()
                .collect(Collectors.toMap(SolvingType::getId, Function.identity()));
        Map<Long, StandardUnit> std = standardUnits.findAllById(typeById.values().stream()
                .map(SolvingType::getStandardUnitId).toList()).stream()
                .collect(Collectors.toMap(StandardUnit::getId, Function.identity()));
        java.util.Comparator<Candidate> best = java.util.Comparator.<Candidate>comparingInt(c -> c.check() ? 1 : 0)
                .thenComparingInt(c -> switch (c.level()) {
                    case "중" -> 0;
                    case "하" -> 1;
                    default -> 2;
                })
                .thenComparingInt(c -> r.baseBookId() != null && c.bookId() == r.baseBookId() ? 0 : 1)
                .thenComparingInt(Candidate::bookOrder);
        List<Long> allIds = scope.candidates().stream().map(Candidate::id).toList();
        Set<Long> withFigure = problems.findAllById(allIds).stream().filter(p -> !p.getFigures().isEmpty())
                .map(Problem::getId).collect(Collectors.toSet());
        List<ComposeDtos.Representative> out = new ArrayList<>();
        for (Map.Entry<Long, List<Candidate>> e : byType.entrySet()) {
            SolvingType t = typeById.get(e.getKey());
            if (t == null) {
                continue;
            }
            List<Candidate> sorted = e.getValue().stream().sorted(best).toList();
            Candidate rep = sorted.getFirst();
            StandardUnit small = std.get(t.getStandardUnitId());
            out.add(new ComposeDtos.Representative(t.getId(), t.getName(), small == null ? null : small.getName(),
                    t.isRepresentative(), rep.id(), sorted.stream().skip(1).limit(10).map(Candidate::id).toList(),
                    sorted.size(), withFigure.contains(rep.id()), rep.check()));
        }
        out.sort(java.util.Comparator.comparing((ComposeDtos.Representative x) -> !x.representativeType()));
        return out;
    }

    // ---------- 범위와 후보 ----------

    record Scope(List<Candidate> candidates, List<Long> simpleIds) {
    }

    Scope scope(ComposeDtos.SelectRequest r) {
        if (r.bookIds() == null || r.bookIds().isEmpty()) {
            throw ApiException.badRequest("교재를 1권 이상 골라 주세요.");
        }
        if (r.unitIds() == null || r.unitIds().isEmpty()) {
            throw ApiException.badRequest("시험 범위(단원)를 골라 주세요.");
        }
        List<Book> chosen = books.findAllById(r.bookIds());
        if (chosen.size() != new HashSet<>(r.bookIds()).size()) {
            throw ApiException.notFound("교재를 찾을 수 없습니다.");
        }
        Long baseBookId = r.mode() == ComposeDtos.Mode.UNIT_ALL ? null : r.baseBookId();
        Book base = baseBookId == null ? null
                : books.findById(baseBookId).orElseThrow(() -> ApiException.notFound("기준 교과서를 찾을 수 없습니다."));
        Set<Integer> grades = chosen.stream().map(Book::getGrade).collect(Collectors.toSet());
        if (base != null) {
            grades.add(base.getGrade());
        }
        if (grades.size() > 1) {
            throw ApiException.badRequest("시험지 하나에는 한 학년의 교재만 고를 수 있습니다.");
        }
        int grade = grades.iterator().next();

        Map<Long, StandardUnit> std = standardUnits.findByGradeOrderBySortOrderAsc(grade).stream()
                .collect(Collectors.toMap(StandardUnit::getId, Function.identity()));
        Map<Long, Unit> allUnits = new HashMap<>();
        Set<Long> bookIdsForUnits = new LinkedHashSet<>(r.bookIds());
        if (base != null) {
            bookIdsForUnits.add(base.getId());
        }
        bookIdsForUnits.forEach(b -> units.findByBookIdOrderBySortOrderAsc(b).forEach(u -> allUnits.put(u.getId(), u)));
        Set<Long> pickedUnits = withChildren(r.unitIds(), allUnits.values());

        List<Problem> all = new ArrayList<>();
        for (Long b : r.bookIds()) {
            all.addAll(problems.findByBookIdAndOriginProblemIdIsNull(b));
        }
        Map<Long, SolvingType> typeById = types.findByStandardUnitIdIn(std.keySet()).stream()
                .collect(Collectors.toMap(SolvingType::getId, Function.identity()));

        Set<Long> scopeSmall = new HashSet<>();
        Set<Long> scopeMid = new HashSet<>();
        if (base != null) {
            pickedUnits.stream().map(allUnits::get).filter(u -> u.getBookId().equals(base.getId()))
                    .forEach(u -> scopeMid.addAll(mids(u, allUnits, std)));
            List<Problem> baseProblems = problems.findByBookIdAndOriginProblemIdIsNull(base.getId()).stream()
                    .filter(p -> pickedUnits.contains(p.getUnitId())).toList();
            Map<Long, Long> counted = baseProblems.stream().filter(p -> p.getStandardUnitId() != null)
                    .collect(Collectors.groupingBy(Problem::getStandardUnitId, Collectors.counting()));
            counted.forEach((small, n) -> {
                if (n >= MIN_PROBLEMS_FOR_SCOPE) {
                    scopeSmall.add(small);
                }
            });
            if (scopeSmall.isEmpty()) {
                // 기준 교과서 문제가 분류되지 않았으면 표준 중단원의 소단원 전부
                std.values().stream().filter(s -> s.getLevel() == UnitLevel.SMALL && scopeMid.contains(s.getParentId()))
                        .forEach(s -> scopeSmall.add(s.getId()));
            }
            if (scopeMid.isEmpty() && scopeSmall.isEmpty() && r.bookIds().stream().anyMatch(b -> !b.equals(base.getId()))) {
                throw ApiException.badRequest("기준 교과서의 단원이 표준 단원에 연결되어 있지 않아 다른 교재에서 범위를 찾을 수 없습니다. 책 화면에서 단원을 확인해 주세요.");
            }
        }

        List<Candidate> out = new ArrayList<>();
        List<Long> simple = new ArrayList<>();
        for (Problem p : all) {
            if (!inScope(p, base, pickedUnits, scopeSmall, scopeMid, allUnits, std)) {
                continue;
            }
            if (p.getQualityStatus() == QualityStatus.EXCLUDED) {
                continue;
            }
            if (r.types() != null && !r.types().isEmpty() && !r.types().contains(p.getType())) {
                continue;
            }
            if (p.isSimple()) {
                simple.add(p.getId());
                continue;
            }
            out.add(candidate(p, std, typeById, allUnits));
        }
        return new Scope(out, simple);
    }

    private static boolean inScope(Problem p, Book base, Set<Long> pickedUnits, Set<Long> scopeSmall, Set<Long> scopeMid,
                                   Map<Long, Unit> allUnits, Map<Long, StandardUnit> std) {
        if (base == null || p.getBookId().equals(base.getId())) {
            // 단원 전체, 또는 기준 교과서: 고른 단원(쪽)에 있는 문제
            return pickedUnits.contains(p.getUnitId());
        }
        if (p.getStandardUnitId() != null) {
            return scopeSmall.contains(p.getStandardUnitId());
        }
        Unit u = allUnits.get(p.getUnitId());
        return u != null && mids(u, allUnits, std).stream().anyMatch(scopeMid::contains);
    }

    private Candidate candidate(Problem p, Map<Long, StandardUnit> std, Map<Long, SolvingType> typeById, Map<Long, Unit> allUnits) {
        StandardUnit small = p.getStandardUnitId() == null ? null : std.get(p.getStandardUnitId());
        int order;
        if (small != null) {
            order = small.getSortOrder();
        } else {
            Unit u = allUnits.get(p.getUnitId());
            order = u == null ? Integer.MAX_VALUE / 2
                    : mids(u, allUnits, std).stream().map(std::get).mapToInt(StandardUnit::getSortOrder).min()
                            .orElse(100_000 + u.getSortOrder());
        }
        SolvingType type = p.getTypeId() == null ? null : typeById.get(p.getTypeId());
        boolean check = p.getQualityStatus() == QualityStatus.CHECK || p.getAnswerStatus() == AnswerStatus.LATER
                || p.getAnswer() == null;
        return new Candidate(p.getId(), p.getBookId() == null ? 0 : p.getBookId(), p.getStandardUnitId(), order, p.getTypeId(),
                type != null && type.isRepresentative(), p.getDifficulty(), p.getType(), check,
                p.getGroup() == null ? null : p.getGroup().getId(), p.getId().intValue());
    }

    /** 책 단원의 표준 중단원. 그 단원에 없으면 위 단원에서 */
    private static Set<Long> mids(Unit u, Map<Long, Unit> allUnits, Map<Long, StandardUnit> std) {
        for (Unit at = u; at != null; at = at.getParentId() == null ? null : allUnits.get(at.getParentId())) {
            Set<Long> ids = at.getStandardUnitIds().stream().filter(std::containsKey).collect(Collectors.toSet());
            if (!ids.isEmpty()) {
                return ids;
            }
        }
        return Set.of();
    }

    /** 고른 단원과 그 아래 단원 */
    private static Set<Long> withChildren(Collection<Long> picked, Collection<Unit> all) {
        Set<Long> out = new LinkedHashSet<>(picked);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Unit u : all) {
                if (u.getParentId() != null && out.contains(u.getParentId()) && out.add(u.getId())) {
                    grew = true;
                }
            }
        }
        return out;
    }

    private static <K, V> Map<K, V> emptyToNull(Map<K, V> m) {
        return m == null || m.isEmpty() ? null : m;
    }

    private static long seed(ComposeDtos.SelectRequest r) {
        return r.seed() == null ? System.nanoTime() : r.seed();
    }
}
