package com.linyi.pighealth.farm.dto;

import com.linyi.pighealth.farm.dto.DashboardRequests;
import com.linyi.pighealth.system.dto.HistoryRequests;

import static com.linyi.pighealth.system.exception.ApiError.*;
import java.time.*;
import java.util.*;

/** Typed API request models. */
public final class ReportExportRequests {
    private ReportExportRequests() {}

    public record Permit(UUID grantId, UUID permissionId, boolean enable, String reason) {}

    public record Request(DashboardRequests.Filter trends, HistoryRequests.Filter audit,
                          AdvancedAnalyticsRequests.Filter advanced) {
        public Request(DashboardRequests.Filter trends, HistoryRequests.Filter audit) {
            this(trends, audit, null);
        }
        // Existing clients, including retry keys already persisted before this API extension,
        // retain their original record representation when advanced is absent.
        @Override public String toString() {
            if (advanced == null) return "Request[trends=" + trends + ", audit=" + audit + "]";
            return "Request[trends=" + trends + ", audit=" + audit + ", advanced=" + advanced + "]";
        }
    }
}
