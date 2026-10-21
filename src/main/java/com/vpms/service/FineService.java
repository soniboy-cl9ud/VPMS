package com.vpms.service;

import com.vpms.dao.FineRepository;
import com.vpms.model.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.*;

public final class FineService {
    private final DashboardService dashboard;
    private final FineRepository fines;
    public FineService(DashboardService dashboard,FineRepository fines) { this.dashboard=dashboard;this.fines=fines; }
    private UserRole access(AuthenticatedUser actor,long location) throws SQLException {
        if(dashboard.locations(actor).stream().noneMatch(value -> value.id()==location)) throw new SecurityException("Location access denied.");
        return fines.currentRole(actor.id());
    }
    private static BigDecimal money(BigDecimal amount,boolean positive) {
        if(amount==null || amount.scale()>2 || amount.signum()<(positive ? 1 : 0) || amount.compareTo(new BigDecimal("9999999999.99"))>0)
            throw new IllegalArgumentException(positive ? "Enter a positive amount with at most two decimal places." : "Invalid decision amount.");
        return amount.setScale(2);
    }
    private static String reason(String reason) {
        String text=reason==null ? "" : reason.trim();
        if(text.isEmpty() || text.length()>255) throw new IllegalArgumentException("Enter a reason of 1–255 characters.");
        return text;
    }
    public FineWorkspace workspace(AuthenticatedUser actor,long location) throws SQLException {
        var role=access(actor,location);
        return new FineWorkspace(role,fines.visits(actor.id(),location),fines.fines(actor.id(),location),fines.waivers(actor.id(),location));
    }
    public FineActionResult issue(AuthenticatedUser actor,long location,long session,BigDecimal rawAmount,String rawReason)
            throws SQLException,FineException {
        access(actor,location);var amount=money(rawAmount,true);String reason=reason(rawReason);
        if(fines.visits(actor.id(),location).stream().noneMatch(value -> value.sessionId()==session)) throw new FineException("Select a parking visit at this location.");
        long before=fines.fines(actor.id(),location).stream().mapToLong(FineRecord::id).max().orElse(0);
        try { return new FineActionResult(fines.issue(actor.id(),session,amount,reason),false); }
        catch(SQLException failure) {
            try {
                var matches=fines.fines(actor.id(),location).stream().filter(value -> value.id()>before && value.sessionId()==session
                        && value.issuedById()==actor.id() && value.kind().equals("MANUAL") && value.amount().compareTo(amount)==0 && value.reason().equals(reason)).toList();
                if(matches.size()==1) return new FineActionResult(matches.getFirst().id(),true);
            } catch(SQLException unavailable) { failure.addSuppressed(unavailable); }
            reject(failure,"Fine rejected. Refresh and check the visit and location access.");throw failure;
        }
    }
    public FineActionResult request(AuthenticatedUser actor,long location,long fineId,BigDecimal rawAmount,String rawReason)
            throws SQLException,FineException {
        if(access(actor,location)!=UserRole.EMPLOYEE) throw new SecurityException("Only employees submit waiver requests.");
        var amount=money(rawAmount,true);String reason=reason(rawReason);
        var pending=fines.waivers(actor.id(),location).stream().filter(value -> value.fineId()==fineId && value.status().equals("PENDING")).findFirst();
        if(pending.isPresent()) return recoverRequest(actor,pending.get(),amount,reason);
        var fine=fines.fines(actor.id(),location).stream().filter(value -> value.id()==fineId).findFirst()
                .orElseThrow(() -> new FineException("Select a fine at this location."));
        if(amount.compareTo(fine.outstanding())>0) throw new FineException("Requested waiver exceeds the current unpaid fine.");
        try { return new FineActionResult(fines.request(actor.id(),fineId,amount,reason),false); }
        catch(SQLException failure) {
            try {
                pending=fines.waivers(actor.id(),location).stream().filter(value -> value.fineId()==fineId && value.status().equals("PENDING")).findFirst();
                if(pending.isPresent()) return recoverRequest(actor,pending.get(),amount,reason);
            } catch(SQLException unavailable) { failure.addSuppressed(unavailable); }
            reject(failure,"Waiver request rejected. Refresh and review existing requests and the remaining fine.");throw failure;
        }
    }
    private static FineActionResult recoverRequest(AuthenticatedUser actor,WaiverRecord waiver,BigDecimal amount,String reason) throws FineException {
        if(waiver.requestedById()==actor.id() && waiver.requestedAmount().compareTo(amount)==0 && waiver.requestReason().equals(reason))
            return new FineActionResult(waiver.id(),true);
        throw new FineException("A waiver request already awaits a decision for this fine. Refresh to review it.");
    }
    public FineActionResult decide(AuthenticatedUser actor,long location,long waiverId,boolean approve,BigDecimal rawAmount,String rawReason)
            throws SQLException,FineException {
        if(access(actor,location)!=UserRole.ADMIN) throw new SecurityException("Only administrators decide waiver requests.");
        var amount=money(rawAmount,approve);String reason=reason(rawReason);
        if(!approve && amount.signum()!=0) throw new IllegalArgumentException("A rejection must approve zero.");
        var waiver=fines.waivers(actor.id(),location).stream().filter(value -> value.id()==waiverId).findFirst()
                .orElseThrow(() -> new FineException("Select a waiver request at this location."));
        if(waiver.requestedById()==actor.id()) throw new SecurityException("You cannot decide your own waiver request.");
        if(!waiver.status().equals("PENDING")) return recoverDecision(actor,waiver,approve,amount,reason);
        if(approve && (amount.compareTo(waiver.requestedAmount())>0 || amount.compareTo(waiver.fineOutstanding())>0))
            throw new FineException("Approval exceeds the requested amount or current unpaid fine. Refresh and review it.");
        try { fines.decide(actor.id(),waiverId,approve,amount,reason);return new FineActionResult(waiverId,false); }
        catch(SQLException failure) {
            try {
                var saved=fines.waivers(actor.id(),location).stream().filter(value -> value.id()==waiverId && !value.status().equals("PENDING")).findFirst();
                if(saved.isPresent()) return recoverDecision(actor,saved.get(),approve,amount,reason);
            } catch(SQLException unavailable) { failure.addSuppressed(unavailable); }
            reject(failure,"Decision rejected. Refresh and review the current fine, request and administrator access.");throw failure;
        }
    }
    private static FineActionResult recoverDecision(AuthenticatedUser actor,WaiverRecord waiver,boolean approve,BigDecimal amount,String reason) throws FineException {
        if(Objects.equals(waiver.decidedById(),actor.id()) && waiver.status().equals(approve ? "APPROVED" : "REJECTED")
                && waiver.approvedAmount().compareTo(amount)==0 && Objects.equals(waiver.decisionReason(),reason)) return new FineActionResult(waiver.id(),true);
        throw new FineException("This request has already been decided. Refresh to view its decision.");
    }
    private static void reject(SQLException failure,String safe) throws FineException {
        if("45000".equals(failure.getSQLState()) || failure.getErrorCode()==1062) throw new FineException(safe);
    }
}
