package com.vpms.dao;

import com.vpms.model.*;
import java.sql.SQLException;

public interface ReportRepository {
    ParkingReport report(long actor,ReportFilter filter) throws SQLException;
}
