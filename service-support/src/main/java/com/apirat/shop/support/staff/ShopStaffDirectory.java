package com.apirat.shop.support.staff;

import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Who works for whom, copied from user-service. */
public class ShopStaffDirectory {

    private final JdbcClient jdbcClient;

    public ShopStaffDirectory(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public record Membership(String ownerKeycloakSub, Set<ShopPermission> permissions) {}

    /** Empty when the person works for no shop. */
    public Optional<Membership> find(String staffKeycloakSub) {
        return jdbcClient
                .sql("""
                        SELECT owner_keycloak_sub, permissions FROM shop_staff
                        WHERE staff_keycloak_sub = :sub AND cardinality(permissions) > 0
                        """)
                .param("sub", staffKeycloakSub)
                .query((rs, rowNum) -> new Membership(
                        rs.getString("owner_keycloak_sub"),
                        Arrays.stream((String[]) rs.getArray("permissions").getArray())
                                .map(ShopPermission::valueOf)
                                .collect(Collectors.toUnmodifiableSet())))
                .optional();
    }

    /**
     * Somebody may now do something else, or nothing any more. Doing it twice changes nothing. Rows without permissions
     * stay, so that an older change that arrives late cannot give access again.
     */
    public void change(
            String staffKeycloakSub, String ownerKeycloakSub, Set<ShopPermission> permissions, Instant changedAt) {
        jdbcClient
                .sql("""
                        INSERT INTO shop_staff (staff_keycloak_sub, owner_keycloak_sub, permissions, changed_at)
                        VALUES (:staff, :owner, :permissions, :changedAt)
                        ON CONFLICT (staff_keycloak_sub) DO UPDATE
                            SET owner_keycloak_sub = EXCLUDED.owner_keycloak_sub,
                                permissions = EXCLUDED.permissions,
                                changed_at = EXCLUDED.changed_at
                            WHERE shop_staff.changed_at <= EXCLUDED.changed_at
                        """)
                .param("staff", staffKeycloakSub)
                .param("owner", ownerKeycloakSub)
                .param("permissions", permissions.stream().map(Enum::name).toArray(String[]::new))
                .param("changedAt", JdbcTimestamps.toUtc(changedAt))
                .update();
    }
}
