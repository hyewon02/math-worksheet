package com.mathworksheet.review;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ocr.OcrEngine;
import com.mathworksheet.ocr.OcrException;
import com.mathworksheet.ocr.OcrResponse;

/**
 * 테스트용 OCR 엔진. 사진 파일 내용(바이트를 ISO-8859-1 글자로 본 것)마다 돌려줄 응답이나 오류를 차례로 정해 둔다. Mathpix를 부르지 않는다.
 */
public class FakeOcrEngine implements OcrEngine {

    private final Map<String, Deque<Object>> answers = new ConcurrentHashMap<>();
    private final ObjectMapper json = new ObjectMapper();
    private int calls;

    public FakeOcrEngine answer(String photoContent, Object... responses) {
        answers.put(photoContent, new ArrayDeque<>(java.util.List.of(responses)));
        return this;
    }

    public int calls() {
        return calls;
    }

    @Override
    public String name() {
        return "mathpix";
    }

    @Override
    public synchronized OcrResponse recognize(Path image) {
        calls++;
        String content;
        try {
            content = new String(Files.readAllBytes(image), StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Deque<Object> queue = answers.get(content);
        if (queue == null || queue.isEmpty()) {
            throw new OcrException("테스트 응답이 없습니다: " + content, false, null);
        }
        Object next = queue.size() > 1 ? queue.poll() : queue.peek();
        if (next instanceof OcrException e) {
            throw e;
        }
        String raw = (String) next;
        try {
            JsonNode root = json.readTree(raw);
            return new OcrResponse(raw, root.path("text").asText(), root.path("line_data").toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
