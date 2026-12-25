package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.user.application.port.ShopStaffRepository;
import com.apirat.shop.user.domain.model.ShopStaffMember;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcShopStaffRepository implements ShopStaffRepository {

    private static final String COLUMNS =
            "s.id, s.owner_keycloak_sub, s.staff_keycloak_sub, s.permissions, s.invited_at, s.accepted_at";
    /** Needs the keycloak_sub of the owner as {@code %s}. */
    private static final String SHOP_NAME = """
            (SELECT a.shop_name FROM seller_applications a JOIN users applicant ON applicant.id = a.user_id
              WHERE applicant.keycloak_sub = %s AND a.status = 'APPROVED'
              ORDER BY a.created_at DESC LIMIT 1)""";

    private final JdbcClient jdbcClient;

    public JdbcShopStaffRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean insert(ShopStaffMember member) {
        return jdbcClient
                        .sql("""
                        INSERT INTO shop_staff (id, owner_keycloak_sub, staff_keycloak_sub, permissions, invited_at)
                        VALUES (:id, :owner, :staff, :permissions, :invitedAt)
                        ON CONFLICT (owner_keycloak_sub, staff_keycloak_sub) DO NOTHING
                        """)
                        .param("id", member.id())
                        .param("owner", member.ownerKeycloakSub())
                        .param("staff", member.staffKeycloakSub())
                        .param("permissions", names(member.permissions()))
                        .param("invitedAt", JdbcTimestamps.toUtc(member.invitedAt()))
                        .update()
                == 1;
    }

    @Override
    public List<StaffRow> findByOwner(String ownerKeycloakSub) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                        , u.username, u.display_name
                        FROM shop_staff s JOIN users u ON u.keycloak_sub = s.staff_keycloak_sub
                        WHERE s.owner_keycloak_sub = :owner
                        ORDER BY s.invited_at, s.id
                        """)
                .param("owner", ownerKeycloakSub)
                .query((rs, row) -> new StaffRow(map(rs), rs.getString("username"), rs.getString("display_name")))
                .list();
    }

    @Override
    public List<ShopRow> findByStaff(String staffKeycloakSub) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + ", owner.display_name, " + SHOP_NAME.formatted("s.owner_keycloak_sub") + """
                         AS shop_name
                        FROM shop_staff s JOIN users owner ON owner.keycloak_sub = s.owner_keycloak_sub
                        WHERE s.staff_keycloak_sub = :staff AND NOT owner.blocked
                        ORDER BY s.accepted_at NULLS LAST, s.invited_at DESC, s.id
                        """)
                .param("staff", staffKeycloakSub)
                .query((rs, row) -> new ShopRow(map(rs), rs.getString("shop_name"), rs.getString("display_name")))
                .list();
    }

    @Override
    public Optional<ShopStaffMember> findForUpdate(UUID id, String keycloakSub) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                         FROM shop_staff s
                        WHERE s.id = :id AND :sub IN (s.owner_keycloak_sub, s.staff_keycloak_sub)
                        FOR UPDATE
                        """)
                .param("id", id)
                .param("sub", keycloakSub)
                .query((rs, row) -> map(rs))
                .optional();
    }

    @Override
    public List<Access> findAccess(String keycloakSub) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                        , NOT owner.blocked AND NOT staff.blocked AS active
                        FROM shop_staff s
                        JOIN users owner ON owner.keycloak_sub = s.owner_keycloak_sub
                        JOIN users staff ON staff.keycloak_sub = s.staff_keycloak_sub
                        WHERE :sub IN (s.owner_keycloak_sub, s.staff_keycloak_sub) AND s.accepted_at IS NOT NULL
                        """)
                .param("sub", keycloakSub)
                .query((rs, row) -> new Access(map(rs), rs.getBoolean("active")))
                .list();
    }

    @Override
    public void updatePermissions(UUID id, Set<ShopPermission> permissions) {
        jdbcClient
                .sql("UPDATE shop_staff SET permissions = :permissions WHERE id = :id")
                .param("permissions", names(permissions))
                .param("id", id)
                .update();
    }

    @Override
    public boolean accept(UUID id, Instant now) {
        try {
            return jdbcClient
                            .sql("""
                            UPDATE shop_staff s SET accepted_at = :now
                            WHERE s.id = :id AND NOT EXISTS (
                                SELECT 1 FROM shop_staff other
                                WHERE other.staff_keycloak_sub = s.staff_keycloak_sub AND other.accepted_at IS NOT NULL)
                            """)
                            .param("now", JdbcTimestamps.toUtc(now))
                            .param("id", id)
                            .update()
                    == 1;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    @Override
    public void delete(UUID id) {
        jdbcClient.sql("DELETE FROM shop_staff WHERE id = :id").param("id", id).update();
    }

    @Override
    public List<ShopStaffMember> deleteByStaff(String staffKeycloakSub) {
        return jdbcClient
                .sql("DELETE FROM shop_staff s WHERE s.staff_keycloak_sub = :staff RETURNING " + COLUMNS)
                .param("staff", staffKeycloakSub)
                .query((rs, row) -> map(rs))
                .list();
    }

    @Override
    public Optional<String> findShopName(String ownerKeycloakSub) {
        return jdbcClient
                .sql("SELECT " + SHOP_NAME.formatted(":owner"))
                .param("owner", ownerKeycloakSub)
                .query((rs, row) -> Optional.ofNullable(rs.getString(1)))
                .single();
    }

    @Override
    public List<String> findStaffWith(String ownerKeycloakSub, ShopPermission permission) {
        return jdbcClient
                .sql("""
                        SELECT s.staff_keycloak_sub
                        FROM shop_staff s JOIN users u ON u.keycloak_sub = s.staff_keycloak_sub
                        WHERE s.owner_keycloak_sub = :owner AND s.accepted_at IS NOT NULL
                          AND :permission = ANY (s.permissions) AND NOT u.blocked
                        """)
                .param("owner", ownerKeycloakSub)
                .param("permission", permission.name())
                .query(String.class)
                .list();
    }

    private static String[] names(Set<ShopPermission> permissions) {
        return new TreeSet<>(permissions).stream().map(Enum::name).toArray(String[]::new);
    }

    private static ShopStaffMember map(ResultSet rs) throws SQLException {
        return new ShopStaffMember(
                rs.getObject("id", UUID.class),
                rs.getString("owner_keycloak_sub"),
                rs.getString("staff_keycloak_sub"),
                Arrays.stream((String[]) rs.getArray("permissions").getArray())
                        .map(ShopPermission::valueOf)
                        .collect(Collectors.toCollection(TreeSet::new)),
                JdbcTimestamps.instant(rs, "invited_at"),
                rs.getObject("accepted_at") == null ? null : JdbcTimestamps.instant(rs, "accepted_at"));
    }
}
