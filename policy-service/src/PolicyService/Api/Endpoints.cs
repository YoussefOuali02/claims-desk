using System.Globalization;
using Microsoft.EntityFrameworkCore;
using PolicyService.Data;
using PolicyService.Domain;

namespace PolicyService.Api;

public record Quote(decimal Approved, decimal Excess, decimal CoverLimit, decimal Payable);

public static class Endpoints
{
    public static void MapPolicyEndpoints(this WebApplication app)
    {
        app.MapGet("/health", async (PolicyDb db, CancellationToken cancellation) =>
            await db.Database.CanConnectAsync(cancellation)
                ? Results.Ok()
                : Results.StatusCode(StatusCodes.Status503ServiceUnavailable));

        var api = app.MapGroup("/internal");

        api.MapGet("/policies", (string holder, PolicyDb db, CancellationToken cancellation) =>
            db.Policies.AsNoTracking().Where(p => p.Holder == holder).OrderBy(p => p.Number).ToListAsync(cancellation));

        api.MapGet("/policies/{number}", async (string number, PolicyDb db, CancellationToken cancellation) =>
            await db.Policies.FindAsync([number], cancellation) is { } policy
                ? Results.Ok(policy)
                : Results.NotFound());

        // The same sum that is used when the payout is recorded, without recording anything.
        api.MapGet("/payout-quote", async (string policy, string amount, PolicyDb db, CancellationToken cancellation) =>
        {
            // Digits and a point only: "1,5" must not read as fifteen.
            if (!decimal.TryParse(amount, NumberStyles.AllowDecimalPoint, CultureInfo.InvariantCulture,
                    out var approved) || approved <= 0)
            {
                return Results.BadRequest();
            }
            if (await db.Policies.FindAsync([policy], cancellation) is not { } found)
            {
                return Results.NotFound();
            }
            return Results.Ok(new Quote(Payout.Cents(approved), found.Excess, found.CoverLimit,
                Payout.Cents(Payout.Payable(approved, found.Excess, found.CoverLimit))));
        });
    }
}
