package com.mathworksheet.problem.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.common.PageResponse;
import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.domain.SearchText;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.service.ProblemDtos.AnswerUpdate;
import com.mathworksheet.problem.service.ProblemDtos.Facets;
import com.mathworksheet.problem.service.ProblemDtos.ProblemView;
import com.mathworksheet.problem.service.ProblemDtos.SearchCondition;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;

/** 문제은행 조회와 정답 수정 */
@Service
public class ProblemService {

    static final int MAX_PAGE_SIZE = 100;

    private final ProblemRepository problems;

    public ProblemService(ProblemRepository problems) {
        this.problems = problems;
    }

    /** 검수 완료되고 휴지통에 없는 문제만 최근 등록 순으로 */
    @Transactional(readOnly = true)
    public PageResponse<ProblemView> search(SearchCondition condition, int page, int size) {
        // 책을 고르면 책 순서(등록할 때 쪽·번호 순으로 저장됨. 나눈 문제가 그 쪽에 남도록 쪽 먼저), 아니면 최근 등록 순
        Sort sort = condition.bookId() != null ? Sort.by(Sort.Order.asc("page"), Sort.Order.asc("id"))
                : Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE), sort);
        return PageResponse.of(problems.findAll(bankSpec(condition), pageable), ProblemView::of);
    }

    /** 칩 숫자: 다른 조건은 그대로, 세는 칸만 바꾼다(품질 상태·형식·난이도) */
    @Transactional(readOnly = true)
    public Facets facets(SearchCondition c) {
        java.util.function.Function<QualityStatus, SearchCondition> byStatus = s -> new SearchCondition(c.textbook(), c.grade(), c.type(), s,
                c.answerMissing(), c.q(), c.bookId(), c.unitId(), c.typeId(), c.difficulty(), c.variants());
        java.util.Map<ProblemType, Long> types = new java.util.LinkedHashMap<>();
        for (ProblemType t : ProblemType.values()) {
            types.put(t, problems.count(bankSpec(new SearchCondition(c.textbook(), c.grade(), t, c.status(), c.answerMissing(), c.q(),
                    c.bookId(), c.unitId(), c.typeId(), c.difficulty(), c.variants()))));
        }
        java.util.Map<String, Long> difficulty = new java.util.LinkedHashMap<>();
        for (String d : List.of("하", "중", "상")) {
            difficulty.put(d, problems.count(bankSpec(new SearchCondition(c.textbook(), c.grade(), c.type(), c.status(), c.answerMissing(), c.q(),
                    c.bookId(), c.unitId(), c.typeId(), d, c.variants()))));
        }
        return new Facets(problems.count(bankSpec(byStatus.apply(null))), problems.count(bankSpec(byStatus.apply(QualityStatus.CHECK))),
                problems.count(bankSpec(byStatus.apply(QualityStatus.EXCLUDED))), types, difficulty);
    }

    @Transactional(readOnly = true)
    public ProblemView get(Long id) {
        return ProblemView.of(find(id));
    }

    static final int MAX_BATCH = 200;

    /** 요청한 순서대로 */
    @Transactional(readOnly = true)
    public List<ProblemView> batch(List<Long> ids) {
        if (ids.size() > MAX_BATCH) {
            throw ApiException.badRequest("한 번에 " + MAX_BATCH + "문제까지 불러올 수 있습니다.");
        }
        java.util.Map<Long, Problem> found = new java.util.HashMap<>();
        problems.findAllById(ids).forEach(p -> found.put(p.getId(), p));
        return ids.stream().map(found::get).filter(Objects::nonNull).map(ProblemView::of).toList();
    }

    /** 정답만 고치는 경우는 시험 변환을 거치지 않는다(설계서 5장). version이 바뀌어 담긴 문제지에 "수정됨"이 뜬다 */
    @Transactional
    public ProblemView updateAnswer(Long id, AnswerUpdate request) {
        Problem problem = find(id);
        if (!Objects.equals(problem.getVersion(), request.version())) {
            throw ApiException.conflict();
        }
        if (request.later()) {
            problem.answerLater();
        } else {
            problem.enterAnswer(request.answer());
        }
        problem.markTeacherTouched();
        problems.flush();
        return ProblemView.of(problem);
    }

    private Problem find(Long id) {
        return problems.findById(id).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다."));
    }

    static Specification<Problem> bankSpec(SearchCondition c) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            // 기본: 원본 문제 중 제외가 아닌 것. 변형 문제는 문제은행에서 기본으로 숨긴다(설계서 6장)
            if (!Boolean.TRUE.equals(c.variants())) {
                where.add(cb.isNull(root.get("originProblemId")));
            }
            if (c.status() != null) {
                where.add(cb.equal(root.get("qualityStatus"), c.status()));
            } else {
                where.add(cb.notEqual(root.get("qualityStatus"), QualityStatus.EXCLUDED));
            }
            if (hasText(c.textbook())) {
                where.add(cb.equal(root.get("textbook"), c.textbook().strip()));
            }
            if (hasText(c.grade())) {
                where.add(cb.equal(root.get("grade"), c.grade().strip()));
            }
            if (c.bookId() != null) {
                where.add(cb.equal(root.get("bookId"), c.bookId()));
            }
            if (c.unitId() != null) {
                where.add(cb.equal(root.get("unitId"), c.unitId()));
            }
            if (c.typeId() != null) {
                where.add(cb.equal(root.get("typeId"), c.typeId()));
            }
            if (hasText(c.difficulty())) {
                where.add(cb.equal(root.get("difficulty"), c.difficulty().strip()));
            }
            if (c.type() != null) {
                where.add(cb.equal(root.get("type"), c.type()));
            }
            if (Boolean.TRUE.equals(c.answerMissing())) {
                where.add(cb.equal(root.get("answerStatus"), AnswerStatus.LATER));
            }
            if (hasText(c.q())) {
                String keyword = SearchText.normalize(c.q());
                if (!keyword.isEmpty()) {
                    where.add(cb.like(root.get("searchText"), "%" + escapeLike(keyword) + "%", '\\'));
                }
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    /** 검색어의 %와 _를 글자 그대로 찾는다 */
    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
