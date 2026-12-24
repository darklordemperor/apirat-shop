package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.ContentReport;
import com.apirat.shop.catalog.domain.model.ContentReport.Complaint;
import com.apirat.shop.catalog.domain.model.ContentReport.Target;
import java.time.Instant;
import java.util.List;

/** Only knows the reports that wait for a decision. */
public interface ContentReportRepository {

    /** Returns false when this person has reported it already. */
    boolean add(Target target, String reporterKeycloakSub, Complaint complaint, Instant now);

    int countBy(String reporterKeycloakSub);

    /** Longest waiting first, without what nobody can see at the moment. */
    ReportPage findAll(int page, int size);

    /** Decides all reports about it. Returns false when there was none. */
    boolean decide(Target target, boolean removed, Instant now);

    record ReportPage(List<ContentReport> items, int page, int size, long totalItems) {
    }
}
