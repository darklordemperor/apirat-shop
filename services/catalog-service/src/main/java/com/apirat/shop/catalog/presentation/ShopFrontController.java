package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ShopFrontRepository.NamedProduct;
import com.apirat.shop.catalog.application.port.ShopFrontRepository.VisibleGroup;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ManageShopFrontUseCase;
import com.apirat.shop.catalog.application.usecase.ManageShopFrontUseCase.EditedFront;
import com.apirat.shop.catalog.application.usecase.ManageShopFrontUseCase.PublicFront;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.ShopFront;
import com.apirat.shop.catalog.domain.model.ShopFront.Group;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductCardResponse;
import com.apirat.shop.catalog.presentation.SellerCatalogController.PictureResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** How a shop looks. Only its owner changes that. */
@RestController
public class ShopFrontController {

    private static final String OF_SELLER = "/api/v1/seller/shop/front";
    private static final String QUICK_REPLIES = "/api/v1/seller/conversations/quick-replies";

    private final ManageShopFrontUseCase fronts;

    public ShopFrontController(ManageShopFrontUseCase fronts) {
        this.fronts = fronts;
    }

    /** Public. */
    @GetMapping("/api/v1/shops/{id}/front")
    public ShopFrontResponse show(@PathVariable UUID id) {
        return ShopFrontResponse.from(fronts.show(id));
    }

    @GetMapping(OF_SELLER)
    @PreAuthorize("hasRole('SELLER')")
    public EditedFrontResponse get(@AuthenticationPrincipal Jwt jwt) {
        return EditedFrontResponse.from(fronts.get(jwt.getSubject()));
    }

    @PutMapping(OF_SELLER)
    @PreAuthorize("hasRole('SELLER')")
    public EditedFrontResponse arrange(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ArrangeRequest request) {
        fronts.arrange(
                jwt.getSubject(),
                request.featuredProductIds(),
                request.groups().stream()
                        .map(group -> new Group(group.id(), group.name().strip(), group.productIds()))
                        .toList());
        return get(jwt);
    }

    /** The body is the file itself. */
    @PutMapping(
            path = OF_SELLER + "/cover",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    @PreAuthorize("hasRole('SELLER')")
    public PictureResponse replaceCover(@AuthenticationPrincipal Jwt jwt, InputStream body) throws IOException {
        return new PictureResponse(fronts.replaceCover(jwt.getSubject(), body.readNBytes(PictureFile.MAX_BYTES + 1)));
    }

    @DeleteMapping(OF_SELLER + "/cover")
    @PreAuthorize("hasRole('SELLER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeCover(@AuthenticationPrincipal Jwt jwt) {
        fronts.removeCover(jwt.getSubject());
    }

    @GetMapping(QUICK_REPLIES)
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    public QuickReplies listQuickReplies(@AuthenticationPrincipal Jwt jwt) {
        return new QuickReplies(fronts.listQuickReplies(jwt.getSubject()));
    }

    /** All of them, in the order in which they are shown. */
    @PutMapping(QUICK_REPLIES)
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveQuickReplies(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody QuickReplies request) {
        fronts.saveQuickReplies(jwt.getSubject(), request.texts());
    }

    public record QuickReplies(@NotNull @Size(max = 20) List<@NotBlank @Size(max = 500) String> texts) {}

    public record ArrangeRequest(
            @NotNull @Size(max = ShopFront.MAX_FEATURED) List<@NotNull UUID> featuredProductIds,
            @NotNull @Size(max = ShopFront.MAX_GROUPS) List<@NotNull @Valid GroupRequest> groups) {}

    /** {@code id} is null for a new group. */
    public record GroupRequest(
            UUID id,
            @NotBlank @Size(max = 50) String name,

            @NotNull @Size(max = ShopFront.MAX_PRODUCTS_IN_GROUP)
            List<@NotNull UUID> productIds) {}

    /** {@code coverUrl} is null without a picture. */
    public record ShopFrontResponse(String coverUrl, List<ProductCardResponse> featured, List<VisibleGroup> groups) {
        static ShopFrontResponse from(PublicFront front) {
            return new ShopFrontResponse(
                    pictureUrl(front.coverPictureId()),
                    front.featured().stream().map(ProductCardResponse::from).toList(),
                    front.groups());
        }
    }

    /** {@code products} names every product that the two lists mention. */
    public record EditedFrontResponse(
            String coverUrl, List<UUID> featuredProductIds, List<Group> groups, List<NamedProduct> products) {
        static EditedFrontResponse from(EditedFront edited) {
            return new EditedFrontResponse(
                    pictureUrl(edited.front().coverPictureId()),
                    edited.front().featuredProductIds(),
                    edited.front().groups(),
                    edited.products());
        }
    }

    private static String pictureUrl(UUID pictureId) {
        return pictureId == null ? null : ManageSellerCatalogUseCase.PICTURE_PATH + pictureId;
    }
}
