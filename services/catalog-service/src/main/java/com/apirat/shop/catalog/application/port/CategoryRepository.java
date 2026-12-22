package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Category;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository {

    List<Category> findAll();

    Optional<Category> findById(UUID id);
}
