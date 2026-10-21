package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import java.math.BigDecimal;
import java.sql.*;
import java.time.*;
import java.util.*;

/** Each ledger is aggregated separately, preventing multiplication by payment/waiver joins. */
public final class JdbcReportRepository implements ReportRepository {
    private final ConnectionFactory connections;
    public JdbcReportRepository(ConnectionFactory connections) {this.connections=connections;}
    private static Calendar utc() {return Calendar.getInstance(TimeZone.getTimeZone("UTC"));}
    private record Site(long id,String name) { }
    private static final class Events {
        long entries,exits;BigDecimal billed=BigDecimal.ZERO,fines=BigDecimal.ZERO,receipts=BigDecimal.ZERO,waivers=BigDecimal.ZERO;
    }
    private record Key(long site,LocalDate day) { }
    private static void instant(PreparedStatement statement,int index,Instant value) throws SQLException {
        statement.setTimestamp(index,Timestamp.from(value),utc());
    }
    @Override public ParkingReport report(long actor,ReportFilter filter) throws SQLException {
        try(var connection=connections.openConnection()) {
            connection.setReadOnly(true);connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);connection.setAutoCommit(false);
            try {
                try(var statement=connection.prepareStatement("SELECT 1 FROM app_user WHERE user_id=? AND role='ADMIN' AND is_active=1")) {
                    statement.setLong(1,actor);try(var rows=statement.executeQuery()) {
                        if(!rows.next()) throw new SecurityException("Reports require an active Admin account.");
                    }
                }
                Instant now;
                try(var statement=connection.createStatement();var rows=statement.executeQuery("SELECT UTC_TIMESTAMP(6)")) {
                    rows.next();now=rows.getTimestamp(1,utc()).toInstant();
                }
                var sites=sites(connection,filter);
                if(filter.locationId()!=null && sites.isEmpty()) throw new IllegalArgumentException("Parking location no longer exists.");
                var events=events(connection,filter);
                var intervals=intervals(connection,filter,now);
                var days=new ArrayList<ParkingReport.Day>();
                for(LocalDate day=filter.from();!day.isAfter(filter.to());day=day.plusDays(1)) {
                    Instant end=day.plusDays(1).atStartOfDay(ReportFilter.ZONE).toInstant();if(end.isAfter(now)) end=now;
                    for(var site:sites) {
                        var value=events.getOrDefault(new Key(site.id(),day),new Events());
                        long occupied=0;
                        for(var visit:intervals.getOrDefault(site.id(),List.of()))
                            if(visit.entry().isBefore(end) && (visit.exit()==null || !visit.exit().isBefore(end))) occupied++;
                        days.add(new ParkingReport.Day(day,site.id(),site.name(),value.entries,value.exits,occupied,
                                value.billed,value.fines,value.receipts,value.waivers));
                    }
                }
                var collections=collections(connection,filter);
                var current=current(connection,sites,now);
                connection.commit();return new ParkingReport(filter,now,days,collections,current);
            } catch(SQLException | RuntimeException failure) {
                try{connection.rollback();}catch(SQLException rollback){failure.addSuppressed(rollback);}throw failure;
            }
        }
    }
    private List<Site> sites(Connection connection,ReportFilter filter) throws SQLException {
        try(var statement=connection.prepareStatement("SELECT location_id,name FROM parking_location WHERE (? IS NULL OR location_id=?) ORDER BY name,location_id")) {
            siteFilter(statement,1,filter);
            try(var rows=statement.executeQuery()) {var result=new ArrayList<Site>();while(rows.next())result.add(new Site(rows.getLong(1),rows.getString(2)));return result;}
        }
    }
    private void siteFilter(PreparedStatement statement,int first,ReportFilter filter) throws SQLException {
        if(filter.locationId()==null) {statement.setNull(first,Types.BIGINT);statement.setNull(first+1,Types.BIGINT);}
        else {statement.setLong(first,filter.locationId());statement.setLong(first+1,filter.locationId());}
    }
    private Map<Key,Events> events(Connection connection,ReportFilter filter) throws SQLException {
        String sql="""
                SELECT location_id,DATE(event_at + INTERVAL 330 MINUTE) AS local_day,kind,COUNT(*) AS n,SUM(amount) AS amount
                FROM (
                  SELECT location_id,entry_at AS event_at,'ENTRY' AS kind,0 AS amount FROM parking_session
                  UNION ALL SELECT location_id,exit_at,'EXIT',0 FROM parking_session WHERE exit_at IS NOT NULL
                  UNION ALL SELECT location_id,issued_at,'BILL',amount FROM v_bill_balance
                  UNION ALL SELECT location_id,issued_at,'FINE',amount FROM v_fine_balance
                  UNION ALL SELECT location_id,paid_at,'RECEIPT',amount FROM v_payment_receipt
                  UNION ALL SELECT f.location_id,w.decided_at,'WAIVER',w.approved_amount
                    FROM waiver_request w JOIN v_fine_balance f ON f.fine_id=w.fine_id WHERE w.status='APPROVED'
                ) events WHERE event_at>=? AND event_at<? AND (? IS NULL OR location_id=?)
                GROUP BY location_id,local_day,kind
                """;
        try(var statement=connection.prepareStatement(sql)) {
            instant(statement,1,filter.start());instant(statement,2,filter.end());siteFilter(statement,3,filter);
            try(var rows=statement.executeQuery()) {
                var result=new HashMap<Key,Events>();
                while(rows.next()) {
                    var value=result.computeIfAbsent(new Key(rows.getLong(1),rows.getDate(2).toLocalDate()),key -> new Events());
                    long n=rows.getLong("n");var amount=rows.getBigDecimal("amount");
                    switch(rows.getString("kind")) {
                        case "ENTRY" -> value.entries=n;case "EXIT" -> value.exits=n;
                        case "BILL" -> value.billed=amount;case "FINE" -> value.fines=amount;
                        case "RECEIPT" -> value.receipts=amount;case "WAIVER" -> value.waivers=amount;
                        default -> throw new SQLException("Unknown report event.");
                    }
                }
                return result;
            }
        }
    }
    private record Interval(Instant entry,Instant exit) { }
    private Map<Long,List<Interval>> intervals(Connection connection,ReportFilter filter,Instant now) throws SQLException {
        try(var statement=connection.prepareStatement("SELECT location_id,entry_at,exit_at FROM parking_session WHERE entry_at<? AND (exit_at IS NULL OR exit_at>=?) AND (? IS NULL OR location_id=?)")) {
            instant(statement,1,filter.end().isBefore(now)?filter.end():now);instant(statement,2,filter.start());siteFilter(statement,3,filter);
            try(var rows=statement.executeQuery()) {
                var result=new HashMap<Long,List<Interval>>();
                while(rows.next()) {
                    Timestamp exit=rows.getTimestamp(3,utc());
                    result.computeIfAbsent(rows.getLong(1),key -> new ArrayList<>()).add(new Interval(rows.getTimestamp(2,utc()).toInstant(),exit==null?null:exit.toInstant()));
                }
                return result;
            }
        }
    }
    private List<ParkingReport.Collection> collections(Connection connection,ReportFilter filter) throws SQLException {
        try(var statement=connection.prepareStatement("""
                SELECT p.location_id,l.name,p.purpose,p.method,COUNT(*) AS n,SUM(p.amount) AS amount
                FROM v_payment_receipt p JOIN parking_location l ON l.location_id=p.location_id
                WHERE p.paid_at>=? AND p.paid_at<? AND (? IS NULL OR p.location_id=?)
                GROUP BY p.location_id,l.name,p.purpose,p.method ORDER BY l.name,p.purpose,p.method
                """)) {
            instant(statement,1,filter.start());instant(statement,2,filter.end());siteFilter(statement,3,filter);
            try(var rows=statement.executeQuery()) {
                var result=new ArrayList<ParkingReport.Collection>();
                while(rows.next())result.add(new ParkingReport.Collection(rows.getLong(1),rows.getString(2),rows.getString(3),rows.getString(4),rows.getLong(5),rows.getBigDecimal(6)));
                return result;
            }
        }
    }
    private List<ParkingReport.Current> current(Connection connection,List<Site> sites,Instant now) throws SQLException {
        // Scalar aggregates intentionally keep the parking, fine and waiver ledgers separate.
        String sql="""
                SELECT
                  (SELECT COUNT(*) FROM v_slot_availability WHERE location_id=?) AS total,
                  (SELECT COUNT(*) FROM v_slot_availability WHERE location_id=? AND availability='AVAILABLE') AS available,
                  (SELECT COUNT(*) FROM v_slot_availability WHERE location_id=? AND availability='OCCUPIED') AS occupied,
                  (SELECT COUNT(*) FROM v_slot_availability WHERE location_id=? AND availability='DISABLED') AS disabled,
                  (SELECT COUNT(*) FROM parking_session WHERE location_id=? AND exit_at IS NULL
                    AND maximum_stay_hours IS NOT NULL AND TIMESTAMPDIFF(MICROSECOND,entry_at,?)>maximum_stay_hours*3600000000) AS overdue,
                  (SELECT COALESCE(SUM(outstanding_amount),0) FROM v_bill_balance WHERE location_id=?) AS parking_due,
                  (SELECT COALESCE(SUM(outstanding_amount),0) FROM v_fine_balance WHERE location_id=?) AS fine_due,
                  (SELECT COUNT(*) FROM waiver_request w JOIN v_fine_balance f ON f.fine_id=w.fine_id
                    WHERE f.location_id=? AND w.status='PENDING') AS pending
                """;
        var result=new ArrayList<ParkingReport.Current>();
        try(var statement=connection.prepareStatement(sql)) {
            for(var site:sites) {
                for(int index:new int[]{1,2,3,4,5,7,8,9})statement.setLong(index,site.id());instant(statement,6,now);
                try(var rows=statement.executeQuery()) {
                    rows.next();result.add(new ParkingReport.Current(site.id(),site.name(),rows.getLong("total"),rows.getLong("available"),
                            rows.getLong("occupied"),rows.getLong("disabled"),rows.getLong("overdue"),rows.getBigDecimal("parking_due"),rows.getBigDecimal("fine_due"),rows.getLong("pending")));
                }
            }
        }
        return result;
    }
}
