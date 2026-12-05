package com.darcode.day03.repository;

import com.darcode.day03.domain.OutboxEvent;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    /**
     * Oldest unpublished events, locked for the current transaction (SELECT ... FOR UPDATE SKIP LOCKED).
     * SKIP LOCKED lets several relay instances work side by side: a row locked by one instance is
     * simply ignored by the others instead of making them wait. Must run inside a transaction.
     * The lock timeout value -2 is how Hibernate expresses SKIP LOCKED.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    List<OutboxEvent> findByPublishedAtIsNullOrderByIdAsc(Limit limit);

    long countByPublishedAtIsNull();
}