package com.mathworksheet.book.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** 책(교과서·문제집) */
@Entity
@Table(name = "book")
public class Book {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", nullable = false, length = 10)
    private BookKind kind;

    @Column(name = "publisher_id", nullable = false)
    private Long publisherId;

    @Column(name = "grade", nullable = false)
    private int grade;

    @Column(name = "semester")
    private Integer semester;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "text_layer", nullable = false, length = 10)
    private TextLayer textLayer;

    @Version
    @Column(name = "version")
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Book() {
    }

    public Book(String title, BookKind kind, Long publisherId, int grade, Integer semester, TextLayer textLayer) {
        this.title = title;
        this.kind = kind;
        this.publisherId = publisherId;
        this.grade = grade;
        this.semester = semester;
        this.textLayer = textLayer;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public BookKind getKind() {
        return kind;
    }

    public Long getPublisherId() {
        return publisherId;
    }

    public int getGrade() {
        return grade;
    }

    public Integer getSemester() {
        return semester;
    }

    public void setSemester(Integer semester) {
        this.semester = semester;
    }

    public TextLayer getTextLayer() {
        return textLayer;
    }

    public void setTextLayer(TextLayer textLayer) {
        this.textLayer = textLayer;
    }

    public Long getVersion() {
        return version;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
