package com.ct.account;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StatementLinkRepository extends JpaRepository<StatementLink, Long> {

    @EntityGraph(attributePaths = "supplier")
    Optional<StatementLink> findByToken(String token);
}
