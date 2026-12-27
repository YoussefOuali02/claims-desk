namespace PolicyService.Messaging;

/// <summary>The topics shared with the claims service, which creates them. The key is the claim's id.</summary>
public static class Topics
{
    public const string ClaimApproved = "claim.approved";
    public const string PayoutRecorded = "payout.recorded";
    public const string ClaimApprovedDead = "claim.approved.dead";
}

public record ClaimApproved(long ClaimId, string PolicyNumber, decimal ApprovedAmount, DateTimeOffset ApprovedAt);

public record PayoutRecorded(long ClaimId, decimal ApprovedAmount, decimal Excess, decimal CoverLimit,
    decimal Amount, DateTime RecordedAt);
