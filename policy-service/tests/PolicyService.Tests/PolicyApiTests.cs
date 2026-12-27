using System.Net;
using System.Net.Http.Headers;
using System.Text.Json;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using PolicyService.Data;

namespace PolicyService.Tests;

public class PolicyApiTests(Containers containers)
{
    private const string Token = "test-only-service-token";

    private WebApplicationFactory<Program> Service(string configuredToken = Token) =>
        new WebApplicationFactory<Program>().WithWebHostBuilder(builder =>
        {
            builder.UseSetting("ConnectionStrings:Policies", containers.Database);
            builder.UseSetting("SERVICE_TOKEN", configuredToken);
        });

    private static HttpClient Caller(WebApplicationFactory<Program> service, string? token = Token)
    {
        var client = service.CreateClient();
        if (token is not null)
        {
            client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        }
        return client;
    }

    private static async Task<JsonElement> Json(HttpClient client, string path)
    {
        var response = await client.GetAsync(path, TestContext.Current.CancellationToken);
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        var body = await response.Content.ReadAsStringAsync(TestContext.Current.CancellationToken);
        return JsonDocument.Parse(body).RootElement;
    }

    private static async Task<HttpStatusCode> Status(HttpClient client, string path) =>
        (await client.GetAsync(path, TestContext.Current.CancellationToken)).StatusCode;

    [Fact]
    public async Task ListsOnlyThatHoldersPolicies()
    {
        await using var service = Service();

        var list = await Json(Caller(service), "/internal/policies?holder=amira");

        var policy = Assert.Single(list.EnumerateArray());
        Assert.Equal("HOME-1001", policy.GetProperty("number").GetString());
        Assert.Equal("amira", policy.GetProperty("holder").GetString());
        Assert.Equal("12 Jasmine Street, Sample Town", policy.GetProperty("address").GetString());
        Assert.Equal(150m, policy.GetProperty("excess").GetDecimal());
        Assert.Equal(10000m, policy.GetProperty("coverLimit").GetDecimal());
        var today = DateOnly.FromDateTime(DateTime.UtcNow);
        Assert.Equal(today.AddYears(-1).ToString("yyyy-MM-dd"), policy.GetProperty("startDate").GetString());
        Assert.Equal(today.AddYears(1).ToString("yyyy-MM-dd"), policy.GetProperty("endDate").GetString());
    }

    [Fact]
    public async Task OnePolicyByNumber()
    {
        await using var service = Service();

        var policy = await Json(Caller(service), "/internal/policies/HOME-1002");

        Assert.Equal("karim", policy.GetProperty("holder").GetString());
        Assert.Equal(300m, policy.GetProperty("excess").GetDecimal());
        Assert.Equal(50000m, policy.GetProperty("coverLimit").GetDecimal());
    }

    [Fact]
    public async Task UnknownPolicyIs404()
    {
        await using var service = Service();

        Assert.Equal(HttpStatusCode.NotFound, await Status(Caller(service), "/internal/policies/HOME-9999"));
        Assert.Equal(HttpStatusCode.NotFound,
            await Status(Caller(service), "/internal/payout-quote?policy=HOME-9999&amount=600"));
    }

    [Fact]
    public async Task QuoteForHome1001()
    {
        await using var service = Service();

        var quote = await Json(Caller(service), "/internal/payout-quote?policy=HOME-1001&amount=600");

        Assert.Equal("600.00", quote.GetProperty("approved").GetRawText());
        Assert.Equal("150.00", quote.GetProperty("excess").GetRawText());
        Assert.Equal("10000.00", quote.GetProperty("coverLimit").GetRawText());
        Assert.Equal("450.00", quote.GetProperty("payable").GetRawText());
    }

    [Theory]
    [InlineData("0")]
    [InlineData("-5")]
    [InlineData("1,5")]
    [InlineData("abc")]
    [InlineData("")]
    public async Task QuoteRefusesAnAmountThatIsNotAboveZero(string amount)
    {
        await using var service = Service();

        Assert.Equal(HttpStatusCode.BadRequest,
            await Status(Caller(service), $"/internal/payout-quote?policy=HOME-1001&amount={amount}"));
    }

    [Fact]
    public async Task NoTokenIs401()
    {
        await using var service = Service();

        Assert.Equal(HttpStatusCode.Unauthorized,
            await Status(Caller(service, null), "/internal/policies?holder=amira"));
    }

    [Fact]
    public async Task WrongTokenIs401()
    {
        await using var service = Service();

        Assert.Equal(HttpStatusCode.Unauthorized,
            await Status(Caller(service, "not-the-token"), "/internal/policies/HOME-1001"));
    }

    [Fact]
    public async Task BlankConfiguredTokenRefusesAll()
    {
        await using var service = Service(configuredToken: "");
        var client = service.CreateClient();
        client.DefaultRequestHeaders.TryAddWithoutValidation("Authorization", "Bearer ");

        Assert.Equal(HttpStatusCode.Unauthorized, await Status(client, "/internal/policies?holder=amira"));
    }

    [Fact]
    public async Task HealthNeedsNoToken()
    {
        await using var service = Service();

        Assert.Equal(HttpStatusCode.OK, await Status(Caller(service, null), "/health"));
    }

    [Fact]
    public async Task SeedingTwiceAddsNothing()
    {
        await using var service = Service();
        using var scope = service.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<PolicyDb>();

        await DemoPolicies.SeedAsync(db, TestContext.Current.CancellationToken);

        Assert.Equal(2, await db.Policies.CountAsync(TestContext.Current.CancellationToken));
    }
}
