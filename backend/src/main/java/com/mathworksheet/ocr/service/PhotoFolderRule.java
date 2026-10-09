package com.mathworksheet.ocr.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 사진 등록 규칙(설계서 5장 1단계, 선생님 안내 "사진 폴더 정리 규칙").
 * <ul>
 *   <li>폴더 규칙 {@code 문제사진\학년\교재명\등록폴더\}에서 학년·교재명을 읽어 입력칸을 미리 채운다. 규칙과 다르면 빈칸</li>
 *   <li>JPG·PNG만 받는다. HEIC는 안내와 함께 거부한다</li>
 *   <li>파일명 순으로 정렬한다(숫자는 크기 순: 2.jpg가 10.jpg보다 앞)</li>
 * </ul>
 */
public final class PhotoFolderRule {

    public static final Set<String> GRADES = Set.of("중1", "중2", "중3", "고1", "고2", "고3", "기타");

    private static final Set<String> ACCEPTED = Set.of("jpg", "jpeg", "png");
    private static final Set<String> HEIC = Set.of("heic", "heif");

    static final String HEIC_MESSAGE = "아이폰 HEIC 사진은 받을 수 없습니다. 카메라 설정을 JPG(높은 호환성)로 바꿔 다시 찍어 주세요.";

    private PhotoFolderRule() {
    }

    /** 경로에서 읽은 학년·교재명. 규칙과 다르면 비어 있다 */
    public record Guess(String grade, String textbook) {

        static final Guess NONE = new Guess(null, null);
    }

    /**
     * @param directories 폴더 이름들(위 → 아래). 폴더 경로 또는 webkitRelativePath에서 파일 이름을 뺀 것
     */
    public static Guess guess(List<String> directories) {
        for (int i = directories.size() - 2; i >= 0; i--) {
            String grade = directories.get(i).strip();
            if (GRADES.contains(grade)) {
                String textbook = directories.get(i + 1).strip();
                return textbook.isEmpty() ? Guess.NONE : new Guess(grade, textbook);
            }
        }
        return Guess.NONE;
    }

    /** "D:\문제사진\중2\쎈 중2-1\10월 1주" 또는 "중2/쎈 중2-1/10월 1주/a.jpg"(includesFile=true) */
    public static List<String> directories(String path, boolean includesFile) {
        List<String> parts = new ArrayList<>();
        for (String p : path.split("[\\\\/]+")) {
            if (!p.isBlank() && !p.endsWith(":")) {
                parts.add(p);
            }
        }
        if (includesFile && !parts.isEmpty()) {
            parts.remove(parts.size() - 1);
        }
        return parts;
    }

    /** 받는 사진이면 empty, 아니면 거부 사유 */
    public static Optional<String> rejection(String fileName) {
        String ext = extension(fileName);
        if (ACCEPTED.contains(ext)) {
            return Optional.empty();
        }
        if (HEIC.contains(ext)) {
            return Optional.of(HEIC_MESSAGE);
        }
        return Optional.of("사진 파일(JPG, PNG)이 아닙니다.");
    }

    /** 저장소에 쓰는 확장자: jpg 또는 png */
    public static String storedExtension(String fileName) {
        return "png".equals(extension(fileName)) ? "png" : "jpg";
    }

    static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 파일 이름만(경로 제거) */
    public static String baseName(String path) {
        String[] parts = path.split("[\\\\/]");
        return parts[parts.length - 1];
    }

    private static final Pattern CHUNK = Pattern.compile("\\d+|\\D+");

    /** 파일명 순. 숫자 부분은 크기로 비교한다(IMG_2 < IMG_10) */
    public static final Comparator<String> FILE_NAME_ORDER = (a, b) -> {
        Matcher ma = CHUNK.matcher(a);
        Matcher mb = CHUNK.matcher(b);
        while (ma.find() && mb.find()) {
            String x = ma.group();
            String y = mb.group();
            int c;
            if (Character.isDigit(x.charAt(0)) && Character.isDigit(y.charAt(0))) {
                c = new java.math.BigInteger(x).compareTo(new java.math.BigInteger(y));
            } else {
                c = x.compareToIgnoreCase(y);
            }
            if (c != 0) {
                return c;
            }
        }
        return a.compareTo(b);
    };

    /**
     * 기존 교재 중 띄어쓰기·대소문자만 다른 이름("쎈중2-1" ↔ "쎈 중2-1"). 정확히 같은 이름이 있으면 empty.
     * 선생님에게 "기존 교재 '…'이 맞나요?"를 묻는 데 쓴다.
     */
    public static Optional<String> similarTextbook(String input, List<String> existing) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }
        String typed = input.strip();
        if (existing.contains(typed)) {
            return Optional.empty();
        }
        String key = squash(typed);
        return existing.stream().filter(e -> squash(e).equals(key)).findFirst();
    }

    private static String squash(String s) {
        return s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}
