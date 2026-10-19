package com.vpms.service;

public final class SchemaUpdateRequiredException extends Exception {
    public SchemaUpdateRequiredException() {
        super("Database update required. Close VPMS and follow docs/OVERSTAY.md to install schema 1.1.0.");
    }
}
