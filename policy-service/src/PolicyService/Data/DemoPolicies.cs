using Microsoft.EntityFrameworkCore;
using PolicyService.Domain;

namespace PolicyService.Data;

/// <summary>Made-up policies for the demo accounts, running a year either side of the first start.</summary>
public static class DemoPolicies
{
    public static async Task SeedAsync(PolicyDb db, CancellationToken cancellation = default)
    {
        if (await db.Policies.AnyAsync(cancellation))
        {
            return;
        }
        var today = DateOnly.FromDateTime(DateTime.UtcNow);
        db.Policies.AddRange(
            new Policy
            {
                Number = "HOME-1001", Holder = "amira", Address = "12 Jasmine Street, Sample Town",
                StartDate = today.AddYears(-1), EndDate = today.AddYears(1), Excess = 150, CoverLimit = 10_000
            },
            new Policy
            {
                Number = "HOME-1002", Holder = "karim", Address = "8 Olive Avenue, Sample Town",
                StartDate = today.AddYears(-1), EndDate = today.AddYears(1), Excess = 300, CoverLimit = 50_000
            });
        await db.SaveChangesAsync(cancellation);
    }
}
