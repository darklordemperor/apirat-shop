package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.BannerRepository;
import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Banner;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The wide pictures on the home page. */
public class ManageBannersUseCase {

    private static final int MAX_SHOWN = 6;

    private final BannerRepository banners;
    private final PictureStorage storage;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageBannersUseCase(
            BannerRepository banners,
            PictureStorage storage,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.banners = banners;
        this.storage = storage;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** What customers see now. */
    public List<Banner> listRunning() {
        return banners.findRunning(Instant.now(clock), MAX_SHOWN);
    }

    public List<Banner> list() {
        return banners.findAll();
    }

    /** Customers see it when it has a picture. */
    public Banner create(String title, String link, Instant startsAt, Instant endsAt, Admin admin) {
        Banner banner = new Banner(UUID.randomUUID(), title, link, startsAt, endsAt, null);
        return save(banner, "BANNER_CREATED", admin);
    }

    public Banner change(UUID id, String title, String link, Instant startsAt, Instant endsAt, Admin admin) {
        return save(new Banner(id, title, link, startsAt, endsAt, require(id).pictureId()), "BANNER_CHANGED", admin);
    }

    public Banner replacePicture(UUID id, byte[] content, Admin admin) {
        PictureFile file = PictureFile.check(content);
        require(id);
        StoredPicture picture = storage.save(file, true);
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            Banner banner = require(id);
            banners.setPicture(id, picture, now);
            if (banner.pictureId() != null) {
                actions.append(admin, "BANNER_CHANGED", target(banner), null, now);
            }
            return require(id);
        });
    }

    public void delete(UUID id, Admin admin) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            Banner banner = require(id);
            banners.delete(id, now);
            actions.append(admin, "BANNER_DELETED", target(banner), null, now);
            return null;
        });
    }

    private Banner save(Banner banner, String action, Admin admin) {
        return transactions.inTransaction(() -> {
            banners.save(banner);
            actions.append(admin, action, target(banner), "→ " + banner.link(), Instant.now(clock));
            return banner;
        });
    }

    private Banner require(UUID id) {
        return banners.findById(id).orElseThrow(() -> new ResourceNotFoundException("Banner not found"));
    }

    private static Target target(Banner banner) {
        return new Target(banner.id(), banner.title());
    }
}
