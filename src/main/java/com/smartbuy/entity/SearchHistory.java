package com.smartbuy.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "search_history", indexes = {
        @Index(name = "idx_search_history_user", columnList = "user_id"),
        @Index(name = "idx_search_history_time", columnList = "searchedAt")
})
public class SearchHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 255)
    private String query;

    @Column(nullable = false, updatable = false)
    private Instant searchedAt;

    public SearchHistory() {
    }

    public SearchHistory(User user, String query) {
        this.user = user;
        this.query = query;
        this.searchedAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (searchedAt == null) {
            searchedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query;
    }

    public Instant getSearchedAt() {
        return searchedAt;
    }
}
