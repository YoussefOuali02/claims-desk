using System.Globalization;
using System.Text;
using System.Text.Json;
using Confluent.Kafka;
using Microsoft.EntityFrameworkCore;
using Npgsql;
using PolicyService.Data;
using PolicyService.Domain;

namespace PolicyService.Messaging;

/// <summary>
/// Records one payout for each approved claim and says so on <see cref="Topics.PayoutRecorded"/>.
/// An approval counts as handled only after the reply is on Kafka, so stopping at any point means it is
/// delivered again; recording it twice changes nothing, and the same reply is sent.
/// </summary>
public class PayoutWorker(IConfiguration configuration, IServiceScopeFactory scopes, ILogger<PayoutWorker> log)
    : BackgroundService
{
    private static readonly TimeSpan FirstWait = TimeSpan.FromSeconds(1);
    private static readonly TimeSpan LongestWait = TimeSpan.FromSeconds(30);
    private const decimal TooLarge = 10_000_000_000m; // the columns hold ten digits before the point

    private readonly string bootstrap = configuration["KAFKA_BOOTSTRAP"]!;

    protected override async Task ExecuteAsync(CancellationToken stopping)
    {
        using var producer = new ProducerBuilder<string, string>(new ProducerConfig
        {
            BootstrapServers = bootstrap,
            Acks = Acks.All,
            MessageTimeoutMs = 10_000,
        }).Build();

        while (!stopping.IsCancellationRequested)
        {
            try
            {
                await Consume(producer, stopping);
            }
            catch (OperationCanceledException) when (stopping.IsCancellationRequested)
            {
                return;
            }
            catch (Exception failure)
            {
                log.LogError(failure, "The Kafka consumer stopped; starting a new one");
                await Task.Delay(FirstWait, stopping);
            }
        }
    }

    private async Task Consume(IProducer<string, string> producer, CancellationToken stopping)
    {
        using var consumer = new ConsumerBuilder<string, string>(new ConsumerConfig
        {
            BootstrapServers = bootstrap,
            GroupId = "policy-service",
            AutoOffsetReset = AutoOffsetReset.Earliest,
            EnableAutoCommit = false,
            // The claims service creates the topics, possibly after this service has started.
            TopicMetadataRefreshIntervalMs = 5_000,
        }).Build();
        consumer.Subscribe(Topics.ClaimApproved);
        var wait = FirstWait;
        try
        {
            while (!stopping.IsCancellationRequested)
            {
                ConsumeResult<string, string> next;
                try
                {
                    next = consumer.Consume(stopping);
                }
                catch (ConsumeException failure)
                {
                    log.LogWarning("Cannot read {Topic}: {Reason}", Topics.ClaimApproved, failure.Error.Reason);
                    await Task.Delay(FirstWait, stopping);
                    continue;
                }

                try
                {
                    await HandleOrSetAside(next.Message, producer, stopping);
                    consumer.Commit(next);
                    wait = FirstWait;
                }
                catch (Exception failure) when (!stopping.IsCancellationRequested)
                {
                    // The database or Kafka, not the message. Read the same one again, so that committing a
                    // later one can never skip it.
                    log.LogError(failure, "Claim {Key} not handled yet; trying again in {Wait}", next.Message.Key, wait);
                    await Task.Delay(wait, stopping);
                    wait = wait * 2 < LongestWait ? wait * 2 : LongestWait;
                    consumer.Seek(next.TopicPartitionOffset);
                }
            }
        }
        finally
        {
            consumer.Close();
        }
    }

    private async Task HandleOrSetAside(Message<string, string> message, IProducer<string, string> producer,
        CancellationToken stopping)
    {
        try
        {
            await Handle(message, producer, stopping);
        }
        // Class 22 is "data exception": a value the database cannot hold, such as a number too large for its
        // column. The message is at fault, so trying again would only hold up every claim behind it.
        catch (PostgresException refused) when (refused.SqlState.StartsWith("22", StringComparison.Ordinal))
        {
            await SetAside(message, $"the database refused it: {refused.MessageText}", producer, stopping);
        }
    }

    private async Task Handle(Message<string, string> message, IProducer<string, string> producer,
        CancellationToken stopping)
    {
        if (Read(message.Value) is not { } approval)
        {
            await SetAside(message, "not a readable approval", producer, stopping);
            return;
        }

        await using var scope = scopes.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<PolicyDb>();
        if (await db.Policies.FindAsync([approval.PolicyNumber], stopping) is not { } policy)
        {
            await SetAside(message, $"unknown policy {approval.PolicyNumber}", producer, stopping);
            return;
        }

        var approved = Payout.Cents(approval.ApprovedAmount);
        var payable = Payout.Cents(Payout.Payable(approved, policy.Excess, policy.CoverLimit));
        await db.Database.ExecuteSqlAsync($"""
            insert into policies.payout
                (claim_id, policy_number, approved_amount, excess, cover_limit, amount, recorded_at)
            values ({approval.ClaimId}, {policy.Number}, {approved}, {policy.Excess}, {policy.CoverLimit},
                {payable}, {DateTime.UtcNow})
            on conflict (claim_id) do nothing
            """, stopping);

        // What is stored is what is sent, so a second delivery repeats the first answer.
        var stored = await db.Payouts.AsNoTracking().SingleAsync(p => p.ClaimId == approval.ClaimId, stopping);
        var reply = new PayoutRecorded(stored.ClaimId, Payout.Cents(stored.ApprovedAmount),
            Payout.Cents(stored.Excess), Payout.Cents(stored.CoverLimit), Payout.Cents(stored.Amount),
            stored.RecordedAt);
        await producer.ProduceAsync(Topics.PayoutRecorded, new Message<string, string>
        {
            Key = stored.ClaimId.ToString(CultureInfo.InvariantCulture),
            Value = JsonSerializer.Serialize(reply, JsonSerializerOptions.Web),
        }, stopping);
    }

    private static ClaimApproved? Read(string? value)
    {
        try
        {
            var approval = value is null
                ? null
                : JsonSerializer.Deserialize<ClaimApproved>(value, JsonSerializerOptions.Web);
            return approval is { ClaimId: > 0, ApprovedAmount: > 0 and < TooLarge }
                && !string.IsNullOrWhiteSpace(approval.PolicyNumber)
                    ? approval
                    : null;
        }
        catch (JsonException)
        {
            return null;
        }
    }

    /// <summary>A message no retry would fix: kept on its own topic, with why.</summary>
    private async Task SetAside(Message<string, string> message, string reason, IProducer<string, string> producer,
        CancellationToken stopping)
    {
        log.LogError("Claim {Key} set aside: {Reason}", message.Key, reason);
        await producer.ProduceAsync(Topics.ClaimApprovedDead, new Message<string, string>
        {
            Key = message.Key,
            Value = message.Value,
            Headers = new Headers { { "reason", Encoding.UTF8.GetBytes(reason) } },
        }, stopping);
    }
}
