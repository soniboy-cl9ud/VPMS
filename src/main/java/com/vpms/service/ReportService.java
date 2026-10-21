package com.vpms.service;

import com.vpms.dao.ReportRepository;
import com.vpms.model.*;
import java.sql.SQLException;
import java.time.*;

public final class ReportService {
    private final ReportRepository reports;
    private final Clock clock;
    public ReportService(ReportRepository reports) {this(reports,Clock.system(ReportFilter.ZONE));}
    public ReportService(ReportRepository reports,Clock clock) {this.reports=reports;this.clock=clock;}
    public ParkingReport load(AuthenticatedUser user,ReportFilter filter) throws SQLException {
        if(user==null || user.role()!=UserRole.ADMIN) throw new SecurityException("Reports are available to Admins only.");
        if(filter==null || filter.to().isAfter(LocalDate.now(clock.withZone(ReportFilter.ZONE))))
            throw new IllegalArgumentException("Report end date cannot be after today.");
        // Repository rechecks the active role in the same consistent snapshot as the report.
        return reports.report(user.id(),filter);
    }
}
