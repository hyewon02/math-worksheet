package com.mathworksheet.pdf.convert;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.mathworksheet.config.AppProperties;
import com.mathworksheet.ocr.MathpixCredentialsProvider;

/** 책 등록의 PDF 변환기 선택(app.pdf.converter): mathpix(기본) 또는 replay(개발용 저장본) */
@Configuration
public class PdfConverterConfig {

    @Bean
    public PdfConverter pdfConverter(AppProperties properties, MathpixCredentialsProvider credentials) {
        AppProperties.Pdf pdf = properties.pdf();
        if ("replay".equals(pdf.converter())) {
            if (pdf.replayDir() == null) {
                throw new IllegalStateException("app.pdf.replay-dir를 지정해 주세요(재생 모드)");
            }
            return new ReplayPdfConverter(pdf.replayDir());
        }
        return new MathpixPdfConverter(credentials::get, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                MathpixPdfConverter.BASE, Duration.ofSeconds(3), Duration.ofMinutes(20), d -> Thread.sleep(d.toMillis()));
    }
}
