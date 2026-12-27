namespace PolicyService.Domain;

/// <summary>One home insurance policy. The holder is the username the claims service knows.</summary>
public class Policy
{
    public required string Number { get; init; }
    public required string Holder { get; init; }
    public required string Address { get; init; }
    public required DateOnly StartDate { get; init; }
    public required DateOnly EndDate { get; init; }
    public required decimal Excess { get; init; }
    public required decimal CoverLimit { get; init; }
}
