package com.mathworksheet.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** V5: 데이터가 있는 v1 DB를 품질 상태로 옮긴다(검수 완료 → 정상, 휴지통 → 제외, 그 밖 → 확인 필요) */
class V5MigrationTest {

    static final String URL = "jdbc:h2:mem:v5migration;DB_CLOSE_DELAY=-1";

    @Test
    void 검수_상태와_휴지통을_품질_상태로_옮기고_사진_표를_지운다() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").target("4").load().migrate();
        try (Connection c = DriverManager.getConnection(URL, "sa", ""); Statement st = c.createStatement()) {
            st.execute("INSERT INTO upload_batch (id, textbook, grade, created_at) VALUES (1, '교재', '중1', NOW())");
            st.execute("INSERT INTO source_image (id, upload_batch_id, file_path, sha256, created_at) VALUES (1, 1, 'a.jpg', '"
                    + "0".repeat(64) + "', NOW())");
            String cols = "INSERT INTO problem (id, type, answer_status, body_markdown, search_text, review_status, deleted_at,"
                    + " created_at, updated_at) VALUES ";
            st.execute(cols + "(1, 'SHORT', 'LATER', '완료', '완료', 'DONE', NULL, NOW(), NOW())");
            st.execute(cols + "(2, 'SHORT', 'LATER', '대기', '대기', 'REVIEW_PENDING', NULL, NOW(), NOW())");
            st.execute(cols + "(3, 'SHORT', 'LATER', '휴지통', '휴지통', 'DONE', NOW(), NOW(), NOW())");
            st.execute("INSERT INTO problem_region (problem_id, source_image_id, x, y, width, height, sort_order)"
                    + " VALUES (1, 1, 0, 0, 10, 10, 1)");
        }

        Flyway.configure().dataSource(URL, "sa", "").load().migrate();

        try (Connection c = DriverManager.getConnection(URL, "sa", ""); Statement st = c.createStatement()) {
            Map<Long, String> status = new LinkedHashMap<>();
            try (ResultSet rs = st.executeQuery("SELECT id, quality_status FROM problem ORDER BY id")) {
                while (rs.next()) {
                    status.put(rs.getLong(1), rs.getString(2));
                }
            }
            assertThat(status).containsExactly(Map.entry(1L, "NORMAL"), Map.entry(2L, "CHECK"), Map.entry(3L, "EXCLUDED"));
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM problem_region WHERE book_file_id IS NULL")) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME IN"
                    + " ('SOURCE_IMAGE', 'UPLOAD_BATCH', 'OCR_RESULT', 'TAG')")) {
                rs.next();
                assertThat(rs.getInt(1)).isZero();
            }
        }
    }
}
