namespace PolicyService.Domain;

/// <summary>The money rule. It exists here and nowhere else.</summary>
public static class Payout
{
    /// <summary>The approved amount less the excess, never below zero and never above the cover limit.</summary>
    public static decimal Payable(decimal approved, decimal excess, decimal coverLimit) =>
        Math.Max(0m, Math.Min(approved - excess, coverLimit));

    /// <summary>Money is always written with two decimals, so zero reads 0.00.</summary>
    public static decimal Cents(decimal amount) => decimal.Round(amount, 2, MidpointRounding.AwayFromZero) + 0.00m;
}
