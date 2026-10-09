package com.mathworksheet.ocr.service;

import java.time.LocalDateTime;
import java.util.List;

import com.mathworksheet.ocr.service.OcrBudget.Estimate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 사진 등록·OCR 작업 API의 요청·응답 */
public final class BatchDtos {

    private BatchDtos() {
    }

    public record FolderRequest(@NotBlank(message = "폴더 경로를 입력해 주세요.") String folderPath) {
    }

    public record FolderRegistration(
            @NotBlank(message = "폴더 경로를 입력해 주세요.") String folderPath,
            @NotBlank(message = "교재명을 입력해 주세요.") @Size(max = 200, message = "교재명은 200자까지 쓸 수 있습니다.") String textbook,
            @NotBlank(message = "학년을 골라 주세요.") String grade) {
    }

    /**
     * 경로에서 읽은 학년·교재명. 규칙과 다르면 비어 있다.
     *
     * @param similarTextbook 띄어쓰기만 다른 기존 교재("기존 교재 '…'이 맞나요?")
     */
    public record PathGuess(String grade, String textbook, String similarTextbook) {
    }

    /** 등록하지 않는 파일과 이유 */
    public record Skipped(String name, String reason) {
    }

    /** 등록 전 폴더 확인: 사진 목록, 거부·중복 파일, 미리 채울 학년·교재명, 예상 요금 */
    public record FolderCheck(String folderName, PathGuess guess, List<String> images, List<Skipped> skipped,
                              Estimate estimate) {
    }

    /**
     * @param ocrStatus  NOT_STARTED(OCR 시작 전) / WAITING / RUNNING / DONE / FAILED
     * @param keyProblem 키 확인 안내가 필요한 실패
     */
    public record ImageView(Long id, String name, String url, Integer width, Integer height, String ocrStatus,
                            int attempts, String error, boolean keyProblem, boolean splitConfirmed) {
    }

    public record BatchView(Long id, String textbook, String grade, String folderName, LocalDateTime createdAt,
                            boolean ocrRequested, List<ImageView> images, List<Skipped> skipped, Estimate estimate) {
    }

    /** 최근 등록 목록 한 줄 */
    /**
     * @param ocrNotStarted 글자 읽기를 아직 시작하지 않은 사진 수(월 한도 확인에서 취소한 등록 등). 화면이 "글자 읽기 시작"을 보여준다
     */
    public record BatchSummary(Long id, String textbook, String grade, String folderName, LocalDateTime createdAt,
                               int images, int ocrDone, int ocrFailed, int splitConfirmed, int ocrNotStarted) {
    }

    /** @param confirmOverLimit 월 한도를 넘어도 진행(확인 창에서 "진행") */
    public record OcrStartRequest(boolean confirmOverLimit) {
    }

    /**
     * @param started      작업을 대기열에 넣었음
     * @param needsConfirm 월 한도를 넘게 됨. 화면이 확인 창을 띄우고 confirmOverLimit=true로 다시 보낸다
     */
    public record OcrStartResult(boolean started, boolean needsConfirm, int queued, String message, Estimate estimate) {
    }

    public record JobView(Long id, Long imageId, Long batchId, String imageName, String textbook, String status,
                          int attempts, String error, boolean keyProblem, LocalDateTime updatedAt) {
    }
}
