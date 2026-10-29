package com.mathworksheet.book.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.Publisher;

public interface PublisherRepository extends JpaRepository<Publisher, Long> {

    Optional<Publisher> findByName(String name);
}
