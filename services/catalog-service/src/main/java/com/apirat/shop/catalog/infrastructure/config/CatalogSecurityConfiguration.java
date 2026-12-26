package com.apirat.shop.catalog.infrastructure.config;

import com.apirat.shop.contracts.security.ShopRole;
import com.apirat.shop.support.staff.ShopStaffDirectory;
import com.apirat.shop.support.staff.ShopStaffFilter;
import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class CatalogSecurityConfiguration {

    @Bean
    public Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ShopStaffDirectory staff) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.requestMatchers(
                                "/actuator/health",
                                "/actuator/health/**",
                                // Read by Prometheus inside the network; the gateway does not route it
                                "/actuator/prometheus",
                                "/v3/api-docs/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/products/**",
                                "/api/v1/categories/**",
                                "/api/v1/shops/**",
                                "/api/v1/banners")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/products/*/views")
                        .permitAll()
                        .requestMatchers("/api/v1/admin/**")
                        .hasRole(ShopRole.ADMIN.name())
                        .requestMatchers("/api/v1/seller/**")
                        .hasAnyAuthority(ShopRole.SELLER.asAuthority(), ShopStaffFilter.STAFF)
                        .anyRequest()
                        .authenticated())
                .addFilterBefore(new ShopStaffFilter(staff), AuthorizationFilter.class)
                .oauth2ResourceServer(
                        oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setPrincipalClaimName("sub");
        converter.setJwtGrantedAuthoritiesConverter(this::extractRealmRoles);
        return converter;
    }

    private Collection<GrantedAuthority> extractRealmRoles(Jwt jwt) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> roles) {
            for (Object role : roles) {
                if (role instanceof String roleName) {
                    for (ShopRole shopRole : ShopRole.values()) {
                        if (shopRole.name().equals(roleName)) {
                            authorities.add(new SimpleGrantedAuthority(shopRole.asAuthority()));
                        }
                    }
                }
            }
        }
        return authorities;
    }
}
