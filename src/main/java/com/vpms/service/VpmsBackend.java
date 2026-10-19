package com.vpms.service;

import com.vpms.model.AuthenticatedUser;
import com.vpms.model.ParkingLocation;
import com.vpms.model.ParkingSlot;
import com.vpms.model.CheckInResult;
import com.vpms.model.CheckoutPreview;
import com.vpms.model.CheckoutResult;
import com.vpms.model.ParkingBill;
import java.util.List;

/** Screen boundary also used by UI smoke checks with synthetic data. */
public interface VpmsBackend {
    AuthenticatedUser login(String username, char[] password) throws Exception;
    List<ParkingLocation> locations(AuthenticatedUser user) throws Exception;
    List<ParkingSlot> slots(AuthenticatedUser user, long locationId) throws Exception;
    CheckInResult checkIn(AuthenticatedUser user, long locationId, long slotId, String plate) throws Exception;
    CheckoutPreview checkoutPreview(AuthenticatedUser user, long locationId, long slotId) throws Exception;
    CheckoutResult checkOut(AuthenticatedUser user, long locationId, long slotId, long expectedSessionId) throws Exception;
    List<ParkingBill> bills(AuthenticatedUser user, long locationId) throws Exception;
    boolean checkDatabase() throws Exception;
    void setPassword(String owner, char[] ownerPassword, String username,
                     char[] newPassword, char[] confirmation) throws Exception;
}
