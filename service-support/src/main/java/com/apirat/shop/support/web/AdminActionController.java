package com.apirat.shop.support.web;

import com.apirat.shop.support.persistence.JdbcAdminActionLog;
import com.apirat.shop.support.persistence.JdbcAdminActionLog.Entry;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Each service answers under its own name, so the gateway can tell them apart. */
@RestController
@RequestMapping("/api/v1/admin/actions/${spring.application.name}")
@PreAuthorize("hasRole('ADMIN')")
public class AdminActionController {

    private static final int MAX_SIZE = 100;

    private final JdbcAdminActionLog actions;

    public AdminActionController(JdbcAdminActionLog actions) {
        this.actions = actions;
    }

    public record EntryPage(List<Entry> items, int page, int size, long totalItems, long totalPages) {}

    @GetMapping
    public EntryPage list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.clamp(size, 1, MAX_SIZE);
        long total = actions.count();
        return new EntryPage(
                actions.find(safeSize, (long) safePage * safeSize),
                safePage,
                safeSize,
                total,
                Math.ceilDiv(total, safeSize));
    }

    /** The admin who sent the request. */
    public static Admin adminOf(Jwt jwt) {
        String username = jwt.getClaimAsString("preferred_username");
        return new Admin(jwt.getSubject(), username == null ? jwt.getSubject() : username);
    }
}
