package com.nexus.ingestion.service;

public final class IngestionResult {

    private int accepted;
    private int duplicates;
    private int rateLimited;
    private int dlqRouted;
    private int rejected;

    public void incrementAccepted() {
        accepted++;
    }

    public void incrementDuplicates() {
        duplicates++;
    }

    public void incrementRateLimited() {
        rateLimited++;
    }

    public void incrementDlqRouted() {
        dlqRouted++;
    }

    public void incrementRejected() {
        rejected++;
    }

    public int accepted() {
        return accepted;
    }

    public int duplicates() {
        return duplicates;
    }

    public int rateLimited() {
        return rateLimited;
    }

    public int dlqRouted() {
        return dlqRouted;
    }

    public int rejected() {
        return rejected;
    }
}
