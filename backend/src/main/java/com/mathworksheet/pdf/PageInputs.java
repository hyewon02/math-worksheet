package com.mathworksheet.pdf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mathworksheet.pdf.inspect.PdfInspector;
import com.mathworksheet.pdf.inspect.PdfInspector.Inspection;
import com.mathworksheet.pdf.inspect.TextLayerReader;
import com.mathworksheet.pdf.layout.MathpixFooter;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.split.PdfProblemSplitter;

/**
 * 변환 원문(쪽 → Mathpix lines.json 쪽 객체)과 PDF 글자 층을 합쳐 문제 나누기 입력을 만든다.
 * 인쇄 쪽 번호는 쪽 레이블 → 글자 층 꼬리말 → Mathpix 쪽 정보 → 앞뒤 추정 순(설계서 5장 A-2). CLI와 앱이 같이 쓴다.
 */
public final class PageInputs {

    public record Loaded(List<PdfProblemSplitter.PageInput> inputs, Inspection inspection) {

        public Map<Integer, MathpixPage> byPage() {
            Map<Integer, MathpixPage> out = new LinkedHashMap<>();
            inputs.forEach(i -> out.put(i.mathpix().page(), i.mathpix()));
            return out;
        }
    }

    private PageInputs() {
    }

    /** @param raw 쪽(파일 안 쪽, 1부터) → Mathpix 쪽 JSON 원문 */
    public static Loaded build(Path pdf, Map<Integer, String> raw) {
        Map<Integer, MathpixPage> mathpix = new LinkedHashMap<>();
        Map<Integer, Integer> mathpixPrinted = new LinkedHashMap<>();
        raw.forEach((p, json) -> {
            MathpixPage mp = MathpixPage.parse(json);
            mathpix.put(p, new MathpixPage(p, mp.width(), mp.height(), mp.lines()));
            Integer n = MathpixFooter.number(mp);
            if (n != null) {
                mathpixPrinted.put(p, n);
            }
        });
        Inspection inspection = PdfInspector.inspect(pdf, mathpixPrinted);
        List<PdfProblemSplitter.PageInput> inputs = new ArrayList<>();
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf.toFile())) {
            for (Map.Entry<Integer, MathpixPage> e : mathpix.entrySet()) {
                inputs.add(new PdfProblemSplitter.PageInput(e.getValue(), TextLayerReader.read(doc, e.getKey()),
                        inspection.pages().get(e.getKey() - 1).printed()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Loaded(inputs, inspection);
    }
}
