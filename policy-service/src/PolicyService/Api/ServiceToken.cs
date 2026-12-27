using System.Security.Cryptography;
using System.Text;

namespace PolicyService.Api;

/// <summary>Only the claims service calls /internal: it must send the token the two of them share.</summary>
public static class ServiceToken
{
    public static void UseServiceToken(this WebApplication app)
    {
        var token = app.Configuration["SERVICE_TOKEN"];
        var expected = Encoding.UTF8.GetBytes($"Bearer {token}");

        app.UseWhen(context => context.Request.Path.StartsWithSegments("/internal"), branch => branch.Use(
            async (context, next) =>
            {
                var sent = Encoding.UTF8.GetBytes(context.Request.Headers.Authorization.ToString());
                // With no token set, nobody gets in.
                if (string.IsNullOrWhiteSpace(token) || !CryptographicOperations.FixedTimeEquals(sent, expected))
                {
                    context.Response.StatusCode = StatusCodes.Status401Unauthorized;
                    return;
                }
                await next();
            }));
    }
}
