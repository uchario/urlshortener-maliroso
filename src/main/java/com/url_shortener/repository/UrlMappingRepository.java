package com.url_shortener.repository;

import com.url_shortener.model.UrlMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UrlMappingRepository extends JpaRepository<UrlMapping, Long> {
    /**
     * Find URL mapping by short code.
     */
    Optional<UrlMapping> findByCode(String code);

    /**
     * Find URL mapping by long URL (for idempotency).
     */
    Optional<UrlMapping> findByLongUrl(String longUrl);

    /**
     * Check if a code already exists.
     */
    boolean existsByCode(String code);

    /**
     * Increment hit count atomically.
     */
    @Modifying
    @Query("UPDATE UrlMapping u SET u.hitCount = u.hitCount + 1 WHERE u.code = :code")
    int incrementHitCount(String code);
}
