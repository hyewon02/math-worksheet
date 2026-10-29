package com.mathworksheet.book.repository;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.BookImport;
import com.mathworksheet.book.domain.ImportState;

public interface BookImportRepository extends JpaRepository<BookImport, Long> {

    Optional<BookImport> findByBookId(Long bookId);

    Optional<BookImport> findFirstByStateInOrderByIdAsc(Collection<ImportState> states);
}
