package com.apirat.shop.support.staff;

import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.contracts.security.ShopRole;
import com.apirat.shop.support.staff.ShopStaffDirectory.Membership;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Below {@code /api/v1/seller/}, staff act for the owner of their shop: the subject of the request becomes the owner's,
 * with the {@link ShopPermission}s they were given but never the role of a seller. So an endpoint is for the owner
 * alone unless it asks for a permission. Everywhere else staff are customers like others.
 *
 * <p>Not a bean, because a servlet container would then run it before the login is checked.
 */
public class ShopStaffFilter extends OncePerRequestFilter {

    /** Everybody who works for a shop, whatever they may do there. */
    public static final String STAFF = "SHOP_STAFF";
    /** The claim with the subject of the person who really asked. */
    public static final String ACTOR = "shop_staff_sub";

    private static final String SELLER_PATHS = "/api/v1/seller/";

    private final ShopStaffDirectory staff;

    public ShopStaffFilter(ShopStaffDirectory staff) {
        this.staff = staff;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + SELLER_PATHS);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken caller) {
            JwtAuthenticationToken effective = effective(caller);
            if (effective != caller) {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(effective);
                SecurityContextHolder.setContext(context);
            }
        }
        chain.doFilter(request, response);
    }

    private JwtAuthenticationToken effective(JwtAuthenticationToken caller) {
        Jwt jwt = caller.getToken();
        if (caller.getAuthorities().stream()
                .anyMatch(authority -> ShopRole.SELLER.asAuthority().equals(authority.getAuthority()))) {
            return new JwtAuthenticationToken(
                    jwt, with(caller.getAuthorities(), List.of(ShopPermission.values())), caller.getName());
        }
        return staff.find(jwt.getSubject())
                .map(membership -> actingFor(membership, jwt))
                .orElse(caller);
    }

    private static JwtAuthenticationToken actingFor(Membership membership, Jwt jwt) {
        Jwt ofOwner = Jwt.withTokenValue(jwt.getTokenValue())
                .headers(headers -> headers.putAll(jwt.getHeaders()))
                .claims(claims -> {
                    claims.putAll(jwt.getClaims());
                    claims.put(ACTOR, jwt.getSubject());
                    claims.put("sub", membership.ownerKeycloakSub());
                })
                .build();
        // Nothing else the person may do comes along
        return new JwtAuthenticationToken(
                ofOwner,
                with(List.of(new SimpleGrantedAuthority(STAFF)), membership.permissions()),
                membership.ownerKeycloakSub());
    }

    private static List<GrantedAuthority> with(
            Collection<? extends GrantedAuthority> authorities, Collection<ShopPermission> permissions) {
        List<GrantedAuthority> all = new ArrayList<>(authorities);
        permissions.forEach(permission -> all.add(new SimpleGrantedAuthority(permission.asAuthority())));
        return all;
    }
}
