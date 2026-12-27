namespace PolicyService.Data;

/// <summary>What one approved claim pays. There is at most one per claim, and it is never recalculated.</summary>
public class PayoutRecord
{
    public required long ClaimId { get; init; }
    public required string PolicyNumber { get; init; }
    public required decimal ApprovedAmount { get; init; }
    public required decimal Excess { get; init; }
    public required decimal CoverLimit { get; init; }
    public required decimal Amount { get; init; }
    public required DateTime RecordedAt { get; init; }
}
