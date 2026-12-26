package com.apirat.shop.catalog.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.catalog.application.usecase.ManageBannersUseCase;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.domain.model.Banner;
import com.apirat.shop.catalog.domain.model.PictureFile;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The wide pictures on the home page. */
@RestController
public class BannerController {

    private static final String OF_ADMIN = "/api/v1/admin/banners";

    private final ManageBannersUseCase banners;

    public BannerController(ManageBannersUseCase banners) {
        this.banners = banners;
    }

    /** Public: those that are shown now. */
    @GetMapping("/api/v1/banners")
    public List<BannerResponse> listRunning() {
        return banners.listRunning().stream().map(BannerResponse::from).toList();
    }

    @GetMapping(OF_ADMIN)
    @PreAuthorize("hasRole('ADMIN')")
    public List<ManagedBannerResponse> list() {
        return banners.list().stream().map(ManagedBannerResponse::from).toList();
    }

    @PostMapping(OF_ADMIN)
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ManagedBannerResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BannerRequest request) {
        return ManagedBannerResponse.from(banners.create(
                request.title().strip(), request.link(), request.startsAt(), request.endsAt(), adminOf(jwt)));
    }

    @PutMapping(OF_ADMIN + "/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ManagedBannerResponse change(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BannerRequest request) {
        return ManagedBannerResponse.from(banners.change(
                id, request.title().strip(), request.link(), request.startsAt(), request.endsAt(), adminOf(jwt)));
    }

    /** The body is the file itself. */
    @PutMapping(
            path = OF_ADMIN + "/{id}/picture",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    @PreAuthorize("hasRole('ADMIN')")
    public ManagedBannerResponse replacePicture(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, InputStream body) throws IOException {
        return ManagedBannerResponse.from(
                banners.replacePicture(id, body.readNBytes(PictureFile.MAX_BYTES + 1), adminOf(jwt)));
    }

    @DeleteMapping(OF_ADMIN + "/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        banners.delete(id, adminOf(jwt));
    }

    /** {@code link} is an address in this shop, never of another website. {@code endsAt} is null for no end. */
    public record BannerRequest(
            @NotBlank @Size(max = 100) String title,

            @NotNull
            @Size(max = 300)
            @Pattern(regexp = "/(?![/\\\\])[^\\s\\\\]*", message = "must be an address in this shop, like /shops/…")
            String link,

            @NotNull Instant startsAt,
            Instant endsAt) {

        @Hidden
        @AssertTrue(message = "must end after it starts")
        public boolean isEndAfterStart() {
            return startsAt == null || endsAt == null || endsAt.isAfter(startsAt);
        }
    }

    public record BannerResponse(UUID id, String title, String link, String imageUrl) {
        static BannerResponse from(Banner banner) {
            return new BannerResponse(banner.id(), banner.title(), banner.link(), pictureUrl(banner));
        }
    }

    /** {@code imageUrl} is null until there is a picture; customers do not see the banner before. */
    public record ManagedBannerResponse(
            UUID id, String title, String link, String imageUrl, Instant startsAt, Instant endsAt) {
        static ManagedBannerResponse from(Banner banner) {
            return new ManagedBannerResponse(
                    banner.id(), banner.title(), banner.link(), pictureUrl(banner), banner.startsAt(), banner.endsAt());
        }
    }

    private static String pictureUrl(Banner banner) {
        return banner.pictureId() == null ? null : ManageSellerCatalogUseCase.PICTURE_PATH + banner.pictureId();
    }
}
