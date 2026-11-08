package com.mathworksheet.problem.figure;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.domain.Figure;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemGroup;
import com.mathworksheet.problem.figure.FigureDtos.FigureResult;
import com.mathworksheet.problem.repository.FigureRepository;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.storage.ImageStorage;

import jakarta.persistence.EntityManager;

/**
 * 문제 그림 넣기: 그림 파일 올리기, 크기, 빼기. 문제 고치기 팝업(설계서 7장)이 쓴다.
 * <p>
 * 서버는 그림 파일과 그림 정보(이름·크기)만 만든다. 본문에 {@code [그림:이름]} 표시를 넣는 것은 화면 편집기가 커서 위치에
 * 하고 선생님이 저장한다(본문을 서버가 고치지 않는다). 그림이 바뀌면 문제 version을 올려 담긴 문제지에 "수정됨"이 뜨게 한다.
 * PDF에서 그림을 렌더링해 넣는 일(설계서 9장)은 1단계에서 책 등록 쪽에 만든다.
 */
@Service
public class FigureService {

    static final int DEFAULT_WIDTH = 50;

    private final ProblemRepository problems;
    private final FigureRepository figures;
    private final ImageStorage storage;
    private final EntityManager entityManager;

    public FigureService(ProblemRepository problems, FigureRepository figures, ImageStorage storage,
                         EntityManager entityManager) {
        this.problems = problems;
        this.figures = figures;
        this.storage = storage;
        this.entityManager = entityManager;
    }

    /** 그림 파일(직접 그린 그래프, 다른 자료의 그림)을 올려 넣는다 */
    @Transactional
    public FigureResult upload(Long problemId, Long version, MultipartFile file, Integer displayWidth, boolean forGroup) {
        Problem problem = find(problemId, version);
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (name.endsWith(".heic") || name.endsWith(".heif")) {
            throw ApiException.badRequest("HEIC 그림은 받을 수 없습니다. JPG나 PNG로 바꿔 올려 주세요.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return attach(problem, FigureImages.normalize(bytes), displayWidth, forGroup);
    }

    @Transactional
    public FigureResult resize(Long problemId, Long version, String marker, int displayWidth) {
        Problem problem = find(problemId, version);
        Figure figure = owned(problem, marker);
        figure.resize(displayWidth);
        return result(problem, figure);
    }

    @Transactional
    public FigureResult restoreOriginal(Long problemId, Long version, String marker) {
        Problem problem = find(problemId, version);
        Figure figure = owned(problem, marker);
        figure.restoreOriginalSize();
        return result(problem, figure);
    }

    /** 그림 목록에서 뺀다. 본문의 [그림:…] 표시는 화면이 함께 지운다. 파일은 저장된 문제지를 위해 남긴다 */
    @Transactional
    public Long remove(Long problemId, Long version, String marker) {
        Problem problem = find(problemId, version);
        owned(problem, marker);
        boolean removed = problem.removeFigure(marker)
                || (problem.getGroup() != null && problem.getGroup().removeFigure(marker));
        if (!removed) {
            throw ApiException.notFound("그림을 찾을 수 없습니다.");
        }
        return bump(problem);
    }

    private FigureResult attach(Problem problem, byte[] png, Integer displayWidth, boolean forGroup) {
        int width = displayWidth == null ? DEFAULT_WIDTH : displayWidth;
        if (width != 30 && width != 50 && width != 80 && width != 100) {
            throw ApiException.badRequest("그림 크기는 단 너비의 30%, 50%, 80%, 100% 중에서 골라 주세요.");
        }
        ProblemGroup group = problem.getGroup();
        if (forGroup && group == null) {
            throw ApiException.badRequest("묶음 문제가 아니라서 공통 지문에 그림을 넣을 수 없습니다.");
        }
        String marker = nextMarker(forGroup ? "g" + group.getId() : "p" + problem.getId());
        String path = storage.saveFigure(marker, new ByteArrayInputStream(png));
        if (forGroup) {
            group.addFigure(marker, path, width);
        } else {
            problem.addFigure(marker, path, width);
        }
        Figure added = (forGroup ? group.getFigures() : problem.getFigures()).stream()
                .filter(f -> f.getMarker().equals(marker)).findFirst().orElseThrow();
        return result(problem, added);
    }

    /**
     * 그림 이름: 문제 그림 p{문제id}_{n}, 공통 지문 그림 g{묶음id}_{n}. 지운 그림의 이름은 다시 쓰지 않는다
     * (파일이 남아 있고 저장된 문제지가 그 파일을 가리킬 수 있다).
     */
    private String nextMarker(String prefix) {
        for (int n = 1; ; n++) {
            String marker = prefix + "_" + n;
            if (figures.findByMarker(marker).isEmpty() && !storage.exists(ImageStorage.figurePath(marker))) {
                return marker;
            }
        }
    }

    private Figure owned(Problem problem, String marker) {
        Optional<Figure> own = problem.getFigures().stream().filter(f -> f.getMarker().equals(marker)).findFirst();
        if (own.isPresent()) {
            return own.get();
        }
        if (problem.getGroup() != null) {
            Optional<Figure> shared = problem.getGroup().getFigures().stream()
                    .filter(f -> f.getMarker().equals(marker)).findFirst();
            if (shared.isPresent()) {
                return shared.get();
            }
        }
        throw ApiException.notFound("이 문제의 그림이 아닙니다: " + marker);
    }

    private FigureResult result(Problem problem, Figure f) {
        Long version = bump(problem);
        return new FigureResult(f.getMarker(), "/api/figures/" + f.getMarker(), f.getDisplayWidth(), f.belongsToGroup(), version);
    }

    /**
     * 그림은 자식 행이라 바뀌어도 문제 version이 오르지 않는다. 담긴 문제지가 "수정됨"을 알도록 문제(와 묶음)를 바꾼 것으로
     * 표시하고 바로 저장해 올라간 version을 돌려준다. (강제 증가 잠금은 DB 값만 올리고 엔티티 값은 그대로라 쓰지 않았다)
     */
    private Long bump(Problem problem) {
        problem.touch();
        if (problem.getGroup() != null) {
            problem.getGroup().touch();
        }
        entityManager.flush();
        return problem.getVersion();
    }

    private Problem find(Long id, Long version) {
        Problem p = problems.findById(id).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다."));
        if (!Objects.equals(p.getVersion(), version)) {
            throw ApiException.conflict();
        }
        // 그림 올리기·크기·빼기는 모두 선생님 작업이다(책 다시 분석 막기에 쓴다)
        p.markTeacherTouched();
        return p;
    }
}
