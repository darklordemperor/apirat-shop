package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.SynonymGroup;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SynonymRepository {

    List<SynonymGroup> findAll();

    Optional<SynonymGroup> findById(UUID id);

    /** Holds back other changes until the current transaction ends. */
    void lock();

    /** Whether another group has one of the words. */
    boolean isTaken(SynonymGroup group);

    void save(SynonymGroup group);

    void delete(UUID id);
}
