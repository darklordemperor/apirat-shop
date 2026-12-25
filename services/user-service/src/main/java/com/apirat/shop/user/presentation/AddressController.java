package com.apirat.shop.user.presentation;

import com.apirat.shop.contracts.validation.ThaiPhoneNumber;
import com.apirat.shop.contracts.validation.ThaiPostalCode;
import com.apirat.shop.user.application.usecase.ManageAddressesUseCase;
import com.apirat.shop.user.application.usecase.ManageAddressesUseCase.AddressDetails;
import com.apirat.shop.user.domain.model.DeliveryAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/addresses")
@PreAuthorize("hasRole('CUSTOMER')")
public class AddressController {

    private final ManageAddressesUseCase addresses;
    private final CurrentUserResolver currentUserResolver;

    public AddressController(ManageAddressesUseCase addresses, CurrentUserResolver currentUserResolver) {
        this.addresses = addresses;
        this.currentUserResolver = currentUserResolver;
    }

    @GetMapping
    public List<AddressResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return addresses.list(userId(jwt)).stream().map(AddressResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AddressResponse add(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AddressRequest request) {
        return AddressResponse.from(addresses.add(userId(jwt), request.toDetails()));
    }

    @PutMapping("/{id}")
    public AddressResponse update(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody AddressRequest request) {
        return AddressResponse.from(addresses.update(userId(jwt), id, request.toDetails()));
    }

    @PutMapping("/{id}/default")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setDefault(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        addresses.setDefault(userId(jwt), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        addresses.delete(userId(jwt), id);
    }

    private UUID userId(Jwt jwt) {
        return currentUserResolver.requireActive(jwt).id();
    }

    /** The same rules as for the address of a checkout. */
    public record AddressRequest(
            @NotBlank @Size(max = 100) String recipientName,

            @NotNull @Pattern(regexp = ThaiPhoneNumber.PATTERN, message = ThaiPhoneNumber.MESSAGE)
            String phone,

            @NotBlank @Size(max = 500) String address,

            @NotNull @Pattern(regexp = ThaiPostalCode.PATTERN, message = ThaiPostalCode.MESSAGE)
            String postalCode) {
        AddressDetails toDetails() {
            return new AddressDetails(recipientName, phone, address, postalCode);
        }
    }

    public record AddressResponse(
            UUID id, String recipientName, String phone, String address, String postalCode, boolean isDefault) {
        static AddressResponse from(DeliveryAddress saved) {
            return new AddressResponse(
                    saved.id(),
                    saved.recipientName(),
                    saved.phone(),
                    saved.address(),
                    saved.postalCode(),
                    saved.isDefault());
        }
    }
}
