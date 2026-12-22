package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.VariantLookup;
import com.apirat.shop.catalog.application.port.VariantLookup.VariantSnapshot;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service reads. The gateway denies /internal/**; callers relay the signed-in user's token.
 */
@RestController
public class InternalVariantController {

    private final VariantLookup variants;

    public InternalVariantController(VariantLookup variants) {
        this.variants = variants;
    }

    @GetMapping("/internal/v1/variants")
    public List<VariantSnapshot> findVariants(@RequestParam @NotEmpty @Size(max = 100) List<UUID> ids) {
        return variants.findByIds(ids);
    }
}
