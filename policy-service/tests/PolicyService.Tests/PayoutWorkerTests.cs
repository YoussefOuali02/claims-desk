using System.Data.Common;
using System.Text;
using System.Text.Json;
using Confluent.Kafka;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.AspNetCore.TestHost;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Diagnostics;
using Microsoft.Extensions.DependencyInjection;

namespace PolicyService.Tests;

public class PayoutWorkerTests(Containers containers)
{
    private static CancellationToken Cancellation => TestContext.Current.CancellationToken;

    private async Task<WebApplicationFactory<Program>> RunningService(IInterceptor? interceptor = null)
    {
        var service = new WebApplicationFactory<Program>().WithWebHostBuilder(builder =>
        {
            builder.UseSetting("ConnectionStrings:Policies", containers.Database);
            builder.UseSetting("SERVICE_TOKEN", "test-only-service-token");
            builder.UseSetting("KAFKA_BOOTSTRAP", containers.Kafka);
            if (interceptor is not null)
            {
                builder.ConfigureTestServices(services => services.ConfigureDbContext<Data.PolicyDb>(
                    options => options.AddInterceptors(interceptor)));
            }
        });
        service.CreateClient(); // starts it
        await Task.CompletedTask;
        return service;
    }

    private static string Approval(long claimId, string amount = "600.00", string policy = "HOME-1001") =>
        $$"""{"claimId":{{claimId}},"policyNumber":"{{policy}}","approvedAmount":{{amount}},"approvedAt":"2026-12-27T10:00:00Z"}""";

    private async Task Publish(string key, string value)
    {
        using var producer = new ProducerBuilder<string, string>(
            new ProducerConfig { BootstrapServers = containers.Kafka }).Build();
        await producer.ProduceAsync("claim.approved", new Message<string, string> { Key = key, Value = value },
            Cancellation);
    }

    /// <summary>The first <paramref name="count"/> messages with one of these keys, in the order they were written.</summary>
    private List<Message<string, string>> Read(string topic, int count, params string[] keys)
    {
        using var consumer = new ConsumerBuilder<string, string>(new ConsumerConfig
        {
            BootstrapServers = containers.Kafka,
            GroupId = Guid.NewGuid().ToString(),
            AutoOffsetReset = AutoOffsetReset.Earliest,
        }).Build();
        consumer.Subscribe(topic);
        var found = new List<Message<string, string>>();
        var until = DateTime.UtcNow.AddSeconds(30);
        while (found.Count < count && DateTime.UtcNow < until)
        {
            var next = consumer.Consume(TimeSpan.FromMilliseconds(200));
            if (next is not null && keys.Contains(next.Message.Key))
            {
                found.Add(next.Message);
            }
        }
        consumer.Close();
        Assert.Equal(count, found.Count);
        return found;
    }

    private async Task<List<Data.PayoutRecord>> Recorded(long claimId)
    {
        await using var db = containers.OpenDatabase();
        return await db.Payouts.Where(p => p.ClaimId == claimId).ToListAsync(Cancellation);
    }

    private static string Figure(Message<string, string> message, string field) =>
        JsonDocument.Parse(message.Value).RootElement.GetProperty(field).GetRawText();

    [Fact]
    public async Task AnApprovalRecordsOnePayoutAndPublishesIt()
    {
        await using var service = await RunningService();

        await Publish("101", Approval(101));

        var reply = Assert.Single(Read("payout.recorded", 1, "101"));
        Assert.Equal("101", Figure(reply, "claimId"));
        Assert.Equal("600.00", Figure(reply, "approvedAmount"));
        Assert.Equal("150.00", Figure(reply, "excess"));
        Assert.Equal("10000.00", Figure(reply, "coverLimit"));
        Assert.Equal("450.00", Figure(reply, "amount"));
        Assert.EndsWith("Z\"", Figure(reply, "recordedAt"));
        var payout = Assert.Single(await Recorded(101));
        Assert.Equal("HOME-1001", payout.PolicyNumber);
        Assert.Equal(450m, payout.Amount);
    }

    [Fact]
    public async Task AnAmountWithinTheExcessRecordsNothingToPay()
    {
        await using var service = await RunningService();

        await Publish("102", Approval(102, amount: "100.00"));

        var reply = Assert.Single(Read("payout.recorded", 1, "102"));
        Assert.Equal("0.00", Figure(reply, "amount"));
    }

    [Fact]
    public async Task TheSameApprovalTwiceRecordsOnceAndPublishesTheSameFigures()
    {
        await using var service = await RunningService();

        await Publish("103", Approval(103));
        // Delivered again, even with another amount: what was recorded stands.
        await Publish("103", Approval(103, amount: "900.00"));

        var replies = Read("payout.recorded", 2, "103");
        Assert.All(replies, reply => Assert.Equal("450.00", Figure(reply, "amount")));
        Assert.Equal(replies[0].Value, replies[1].Value);
        Assert.Single(await Recorded(103));
    }

    [Theory]
    [InlineData("u1", "not json")]
    [InlineData("u2", "{}")]
    [InlineData("u3", "null")]
    [InlineData("u4", """{"claimId":104,"policyNumber":"HOME-1001","approvedAmount":-5}""")]
    [InlineData("u5", """{"claimId":104,"policyNumber":"HOME-1001","approvedAmount":10000000000}""")]
    // These two read well, but the database refuses them: no retry would change that.
    [InlineData("u6", """{"claimId":104,"policyNumber":"HOME-1001","approvedAmount":9999999999.999}""")]
    [InlineData("u7", """{"claimId":104,"policyNumber":"HOME\u00001001","approvedAmount":5}""")]
    public async Task AnUnreadableMessageGoesToTheDeadTopicAndTheNextIsStillRecorded(string key, string value)
    {
        await using var service = await RunningService();
        var next = 200 + int.Parse(key[1..]);

        await Publish(key, value);
        await Publish(next.ToString(), Approval(next));

        var dead = Assert.Single(Read("claim.approved.dead", 1, key));
        Assert.Equal(value, dead.Value);
        Assert.NotEmpty(Encoding.UTF8.GetString(dead.Headers.GetLastBytes("reason")));
        Read("payout.recorded", 1, next.ToString());
    }

    [Fact]
    public async Task AnUnknownPolicyGoesToTheDeadTopic()
    {
        await using var service = await RunningService();

        await Publish("105", Approval(105, policy: "HOME-9999"));

        var dead = Assert.Single(Read("claim.approved.dead", 1, "105"));
        Assert.Contains("HOME-9999", Encoding.UTF8.GetString(dead.Headers.GetLastBytes("reason")));
        Assert.Empty(await Recorded(105));
    }

    [Fact]
    public async Task ADatabaseFailureIsRetriedNotSkipped()
    {
        var failOnce = new FailFirstPayoutInsert();
        await using var service = await RunningService(failOnce);

        await Publish("106", Approval(106));
        await Publish("107", Approval(107));

        var replies = Read("payout.recorded", 2, "106", "107");
        Assert.Equal(["106", "107"], replies.Select(reply => reply.Key));
        Assert.True(failOnce.Failed);
        Assert.Single(await Recorded(106));
    }

    private sealed class FailFirstPayoutInsert : DbCommandInterceptor
    {
        public bool Failed { get; private set; }

        public override ValueTask<InterceptionResult<int>> NonQueryExecutingAsync(DbCommand command,
            CommandEventData eventData, InterceptionResult<int> result, CancellationToken cancellationToken = default)
        {
            if (!Failed && command.CommandText.Contains("insert into policies.payout"))
            {
                Failed = true;
                throw new TimeoutException("the database did not answer");
            }
            return base.NonQueryExecutingAsync(command, eventData, result, cancellationToken);
        }
    }
}
