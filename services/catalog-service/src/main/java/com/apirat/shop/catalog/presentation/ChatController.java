package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ConversationRepository.Summary;
import com.apirat.shop.catalog.application.port.ConversationRepository.SummaryPage;
import com.apirat.shop.catalog.application.usecase.ChatUseCase;
import com.apirat.shop.catalog.application.usecase.ChatUseCase.Range;
import com.apirat.shop.catalog.application.usecase.ChatUseCase.Thread;
import com.apirat.shop.catalog.application.usecase.ReportChatUseCase;
import com.apirat.shop.catalog.domain.model.ChatMessage;
import com.apirat.shop.catalog.domain.model.PictureFile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The page asks again every few seconds for what came {@code after} the last message it has. */
@RestController
public class ChatController {

    private static final String OF_CUSTOMER = "/api/v1/conversations";
    private static final String OF_SHOP = "/api/v1/seller/conversations";

    private final ChatUseCase chat;
    private final ReportChatUseCase reports;

    public ChatController(ChatUseCase chat, ReportChatUseCase reports) {
        this.chat = chat;
        this.reports = reports;
    }

    @GetMapping(OF_CUSTOMER)
    @PreAuthorize("hasRole('CUSTOMER')")
    public ConversationPageResponse listOfCustomer(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ConversationPageResponse.from(chat.listOfCustomer(jwt.getSubject(), page, size));
    }

    @GetMapping(OF_CUSTOMER + "/{shopId}/messages")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ThreadResponse readAsCustomer(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID shopId,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) Long after) {
        return ThreadResponse.from(chat.readAsCustomer(jwt.getSubject(), shopId, new Range(before, after)));
    }

    /** Sends a message that is only a picture. */
    @PostMapping(
            path = OF_CUSTOMER + "/{shopId}/pictures",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendPictureAsCustomer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID shopId, InputStream body)
            throws IOException {
        chat.sendPictureAsCustomer(jwt.getSubject(), name(jwt), shopId, body.readNBytes(PictureFile.MAX_BYTES + 1));
    }

    @GetMapping(OF_CUSTOMER + "/{shopId}/pictures/{pictureId}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<byte[]> pictureForCustomer(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID shopId, @PathVariable UUID pictureId) {
        return picture(chat.pictureForCustomer(jwt.getSubject(), shopId, pictureId));
    }

    @PostMapping(OF_CUSTOMER + "/{shopId}/messages")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void writeAsCustomer(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID shopId, @Valid @RequestBody MessageRequest request) {
        chat.writeAsCustomer(jwt.getSubject(), name(jwt), shopId, request.text().strip(), request.productId());
    }

    @PostMapping(OF_CUSTOMER + "/{shopId}/read")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markReadByCustomer(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID shopId, @Valid @RequestBody ReadRequest request) {
        chat.markReadByCustomer(jwt.getSubject(), shopId, request.until());
    }

    /** Asks an admin to read the conversation. */
    @PostMapping(OF_CUSTOMER + "/{shopId}/report")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reportAsCustomer(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID shopId, @Valid @RequestBody ReportRequest request) {
        reports.reportAsCustomer(jwt.getSubject(), shopId, request.reason().strip());
    }

    @GetMapping(OF_SHOP)
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    public ConversationPageResponse listOfShop(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ConversationPageResponse.from(chat.listOfShop(jwt.getSubject(), page, size));
    }

    @GetMapping(OF_SHOP + "/{id}/messages")
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    public ThreadResponse readAsShop(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) Long after) {
        return ThreadResponse.from(chat.readAsShop(jwt.getSubject(), id, new Range(before, after)));
    }

    @PostMapping(OF_SHOP + "/{id}/messages")
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void writeAsShop(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody MessageRequest request) {
        chat.writeAsShop(jwt.getSubject(), id, request.text().strip());
    }

    @PostMapping(
            path = OF_SHOP + "/{id}/pictures",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendPictureAsShop(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, InputStream body)
            throws IOException {
        chat.sendPictureAsShop(jwt.getSubject(), id, body.readNBytes(PictureFile.MAX_BYTES + 1));
    }

    @GetMapping(OF_SHOP + "/{id}/pictures/{pictureId}")
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    public ResponseEntity<byte[]> pictureForShop(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID pictureId) {
        return picture(chat.pictureForShop(jwt.getSubject(), id, pictureId));
    }

    @PostMapping(OF_SHOP + "/{id}/read")
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markReadByShop(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ReadRequest request) {
        chat.markReadByShop(jwt.getSubject(), id, request.until());
    }

    @PostMapping(OF_SHOP + "/{id}/report")
    @PreAuthorize("hasAuthority('SHOP_CHAT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reportAsShop(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ReportRequest request) {
        reports.reportAsShop(jwt.getSubject(), id, request.reason().strip());
    }

    private static String name(Jwt jwt) {
        String username = jwt.getClaimAsString("preferred_username");
        return username == null || username.isBlank() ? jwt.getSubject() : username;
    }

    /** Only the browser of the one who asked may keep it. */
    static ResponseEntity<byte[]> picture(PictureFile picture) {
        return ResponseEntity.ok()
                .cacheControl(
                        CacheControl.maxAge(Duration.ofDays(1)).cachePrivate().immutable())
                .contentType(MediaType.parseMediaType(picture.contentType()))
                .body(picture.content());
    }

    /** {@code productId} only counts for customers. */
    public record MessageRequest(@NotBlank @Size(max = 1000) String text, UUID productId) {}

    /** {@code until} is the id of the newest message that was seen. */
    public record ReadRequest(@NotNull Long until) {}

    public record ReportRequest(@NotBlank @Size(max = 500) String reason) {}

    /** {@code open} is false when no more can be written. */
    public record ThreadResponse(
            String name,
            boolean open,
            boolean closedByAdmin,
            boolean reported,
            long otherReadId,
            List<ChatMessage> messages) {
        static ThreadResponse from(Thread thread) {
            return new ThreadResponse(
                    thread.name(),
                    thread.open(),
                    thread.closedByAdmin(),
                    thread.reported(),
                    thread.otherReadId(),
                    thread.messages());
        }
    }

    public record ConversationResponse(
            UUID id,
            UUID shopId,
            String name,
            String lastText,
            boolean lastFromShop,
            Instant lastMessageAt,
            long unread) {
        static ConversationResponse from(Summary summary) {
            return new ConversationResponse(
                    summary.id(),
                    summary.shopId(),
                    summary.name(),
                    summary.lastText(),
                    summary.lastFromShop(),
                    summary.lastMessageAt(),
                    summary.unread());
        }
    }

    public record ConversationPageResponse(
            List<ConversationResponse> items, int page, int size, long totalItems, long totalPages) {
        static ConversationPageResponse from(SummaryPage page) {
            return new ConversationPageResponse(
                    page.items().stream().map(ConversationResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }
}
