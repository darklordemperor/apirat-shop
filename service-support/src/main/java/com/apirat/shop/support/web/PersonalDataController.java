package com.apirat.shop.support.web;

import com.apirat.shop.support.port.PersonalData;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Gives everybody what a service knows about them. Each service answers under its own name, so the gateway can tell them
 * apart. Imported by the services that have {@link PersonalData}.
 */
@RestController
public class PersonalDataController {

    private final PersonalData personalData;

    public PersonalDataController(PersonalData personalData) {
        this.personalData = personalData;
    }

    @GetMapping("/api/v1/my-data/${spring.application.name}")
    public ResponseEntity<String> export(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_JSON)
                .body(personalData.export(jwt.getSubject()));
    }
}
