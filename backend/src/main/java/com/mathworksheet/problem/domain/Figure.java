package com.mathworksheet.problem.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 잘라낸 그림. 본문의 {@code [그림:marker]} 표시와 이미지 파일을 잇는다.
 * 문제 또는 묶음 중 한쪽에만 속한다(DB 제약 ck_figure_owner).
 */
@Entity
@Table(name = "figure")
public class Figure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "problem_id")
    private Problem problem;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private ProblemGroup group;

    @Column(nullable = false, unique = true, length = 50)
    private String marker;

    /** 이미지 저장소 기준 상대 경로(예: figures/12/1234_1.png) */
    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    /** 단 너비 대비 %(30/50/80/100) */
    @Column(name = "display_width", nullable = false)
    private int displayWidth;

    /** 인쇄 너비(cm). 있으면 display_width보다 먼저 쓴다(설계서 9장). 선생님이 크기를 고르면 비운다 */
    @Column(name = "width_cm")
    private Double widthCm;

    /** 처음 잘라내거나 올린 그림(손질 전). 비어 있으면 filePath가 처음 그림이다 */
    /** 처음 인쇄 크기(V13). 선생님이 %로 바꿔도 남아 '원본 크기'로 되돌린다 */
    @Column(name = "original_width_cm")
    private Double originalWidthCm;

    @Column(name = "original_path", length = 500)
    private String originalPath;

    /** 손질 내용 JSON(흑백 정리·회전·지우개). 비어 있으면 손질하지 않음 */
    @jakarta.persistence.Lob
    @Column(name = "edit_recipe")
    private String editRecipe;

    protected Figure() {
    }

    public static Figure ofProblem(Problem problem, String marker, String filePath, int sortOrder, int displayWidth) {
        Figure f = new Figure(marker, filePath, sortOrder, displayWidth);
        f.problem = problem;
        return f;
    }

    public static Figure ofGroup(ProblemGroup group, String marker, String filePath, int sortOrder, int displayWidth) {
        Figure f = new Figure(marker, filePath, sortOrder, displayWidth);
        f.group = group;
        return f;
    }

    private Figure(String marker, String filePath, int sortOrder, int displayWidth) {
        this.marker = marker;
        this.filePath = filePath;
        this.sortOrder = sortOrder;
        this.displayWidth = displayWidth;
    }

    /** 표시 크기(단 너비 대비 %). 30/50/80/100 */
    public void resize(int displayWidth) {
        if (displayWidth != 30 && displayWidth != 50 && displayWidth != 80 && displayWidth != 100) {
            throw com.mathworksheet.common.ApiException.badRequest("그림 크기는 단 너비의 30%, 50%, 80%, 100% 중에서 골라 주세요.");
        }
        this.displayWidth = displayWidth;
        this.widthCm = null;
    }

    public void printWidth(Double widthCm) {
        this.widthCm = widthCm;
        if (originalWidthCm == null) {
            this.originalWidthCm = widthCm;
        }
    }

    /** 원래 인쇄 크기로 되돌린다. 처음 크기를 모르는 그림(선생님이 올린 그림 등)은 할 수 없다 */
    public void restoreOriginalSize() {
        if (originalWidthCm == null) {
            throw com.mathworksheet.common.ApiException.badRequest("이 그림은 원본 크기를 모릅니다. 30~100% 중에서 골라 주세요.");
        }
        this.widthCm = originalWidthCm;
    }

    public Double getOriginalWidthCm() {
        return originalWidthCm;
    }

    public Double getWidthCm() {
        return widthCm;
    }

    /**
     * 손질한 그림으로 바꾼다. 처음 그림은 남겨 두고 새 파일을 가리킨다(옛 파일은 저장된 문제지가 쓸 수 있어 덮어쓰지 않음).
     */
    public void edited(String newPath, String recipeJson) {
        if (originalPath == null) {
            originalPath = filePath;
        }
        this.filePath = newPath;
        this.editRecipe = recipeJson;
    }

    /** 처음 그림으로 되돌린다 */
    public void revert() {
        if (originalPath != null) {
            this.filePath = originalPath;
        }
        this.editRecipe = null;
    }

    /** 손질의 출발점: 처음 잘라내거나 올린 그림 */
    public String getOriginalPath() {
        return originalPath != null ? originalPath : filePath;
    }

    public String getEditRecipe() {
        return editRecipe;
    }

    public boolean belongsToGroup() {
        return group != null;
    }

    public String getMarker() {
        return marker;
    }

    public String getFilePath() {
        return filePath;
    }

    public int getDisplayWidth() {
        return displayWidth;
    }
}
