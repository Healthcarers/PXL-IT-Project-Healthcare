package be.pxl.healthcareapi.admin.dto;

public record AdminStatsResponse(
        long totalAccounts,
        long lectoren,
        long cursisten
) {
}
