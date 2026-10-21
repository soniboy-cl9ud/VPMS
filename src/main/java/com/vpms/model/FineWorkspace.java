package com.vpms.model;

import java.util.List;

public record FineWorkspace(UserRole currentRole, List<FineVisit> visits, List<FineRecord> fines, List<WaiverRecord> waivers) {
    public FineWorkspace { visits=List.copyOf(visits); fines=List.copyOf(fines); waivers=List.copyOf(waivers); }
}
