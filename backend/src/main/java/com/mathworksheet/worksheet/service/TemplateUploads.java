package com.mathworksheet.worksheet.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.worksheet.FormatSettings;
import com.mathworksheet.worksheet.docx.TemplateInspector;
import com.mathworksheet.worksheet.domain.Template;
import com.mathworksheet.worksheet.repository.TemplateRepository;

/**
 * 형식 파일 올리기(6-3, 설계서 8장 "형식 파일 등록 검사"): 필수 스타일·빈칸 검사를 통과한 .docx만 받는다.
 * 단 수·풀이 공간 같은 배치 값은 선생님이 고른 내장 형식과 같게 둔다(형식 파일은 글꼴·머리말 모양만 바꾼다).
 */
@Service
public class TemplateUploads {

    static final long MAX_BYTES = 20L * 1024 * 1024;

    private final TemplateRepository templates;
    private final TemplateInspector inspector;
    private final AppPaths paths;

    public TemplateUploads(TemplateRepository templates, TemplateInspector inspector, AppPaths paths) {
        this.templates = templates;
        this.inspector = inspector;
        this.paths = paths;
    }

    /** @return 저장한 형식과 검사 경고(통과했지만 알려 줄 것) */
    public record Uploaded(WorksheetDtos.TemplateView template, java.util.List<String> warnings) {
    }

    @Transactional
    public Uploaded upload(String name, Long baseId, MultipartFile file) {
        if (name == null || name.isBlank()) {
            throw ApiException.badRequest("형식 이름을 적어 주세요.");
        }
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("형식 파일(.docx)을 골라 주세요.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw ApiException.badRequest("형식 파일이 너무 큽니다(20MB까지).");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!original.endsWith(".docx")) {
            throw ApiException.badRequest("Word 파일(.docx)만 올릴 수 있습니다. 한글(.hwp) 파일은 Word로 저장해서 올려 주세요.");
        }
        Template base = templates.findById(baseId).orElseThrow(() -> ApiException.badRequest("배치를 따라 할 형식을 골라 주세요."));
        Path dir = paths.templates();
        String fileName = "uploaded-" + UUID.randomUUID().toString().substring(0, 8) + ".docx";
        Path tmp = null;
        try {
            Files.createDirectories(dir);
            tmp = Files.createTempFile(dir, "upload", ".docx");
            file.transferTo(tmp);
            TemplateInspector.Result check = inspector.inspect(tmp);
            if (!check.passed()) {
                throw ApiException.badRequest("형식 파일 검사에서 고칠 것이 있습니다: " + String.join(" / ", check.errors()));
            }
            Files.move(tmp, dir.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
            tmp = null;
            FormatSettings b = base.toSettings();
            Template t = templates.save(Template.uploaded(fileName, new FormatSettings(name.strip(), b.space(), b.choices5Max(),
                    b.choices3Max(), b.columns(), b.columnWidthCm())));
            return new Uploaded(new WorksheetDtos.TemplateView(t.getId(), t.getName(), t.getColumnCount(), false), check.warnings());
        } catch (IOException e) {
            throw new UncheckedIOException("형식 파일을 저장할 수 없습니다", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 임시 파일은 다음에 지워도 된다
                }
            }
        }
    }
}
