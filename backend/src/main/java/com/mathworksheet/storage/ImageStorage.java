package com.mathworksheet.storage;

import java.io.InputStream;
import java.nio.file.Path;

/**
 * 이미지 저장소. 나중에 클라우드로 옮길 때 이 구현만 바꾼다(3장 "확장 대비").
 * DB에는 여기서 돌려준 상대 경로만 저장한다(6장).
 */
public interface ImageStorage {

    /** 등록한 사진 사본 저장. 반환값은 저장소 기준 상대 경로(예: originals/2026/10/123.jpg) */
    String saveOriginal(long sourceImageId, String extension, InputStream content);

    /** 잘라낸 그림 저장. 반환값은 상대 경로(예: figures/12/1234_1.png) */
    String saveFigure(long problemId, int order, InputStream content);

    /**
     * 검수 화면에서 잘라내거나 올린 그림(PNG) 저장. 반환값은 상대 경로(예: figures/p10/p101_1.png).
     * 그림을 지워도 파일은 남긴다(저장된 문제지 스냅샷이 경로를 가리킴).
     */
    String saveFigure(String marker, InputStream content);

    boolean exists(String relativePath);

    /** 손질한 그림을 새 파일로(figures/p10/p101_1-2.png). 옛 파일은 저장된 문제지를 위해 남긴다 */
    default String saveFigureVersion(String marker, InputStream content) {
        String base = figurePath(marker).replaceFirst("\\.png$", "");
        for (int n = 2; ; n++) {
            String path = base + "-" + n + ".png";
            if (!exists(path)) {
                return saveAt(path, content);
            }
        }
    }

    /** 상대 경로에 그대로 저장 */
    String saveAt(String relativePath, InputStream content);

    /** {@link #saveFigure(String, InputStream)}가 쓸 상대 경로 */
    static String figurePath(String marker) {
        return "figures/" + marker.substring(0, Math.min(3, marker.length())) + "/" + marker + ".png";
    }

    Path resolve(String relativePath);
}
