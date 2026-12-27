using Confluent.Kafka;
using Confluent.Kafka.Admin;
using Microsoft.EntityFrameworkCore;
using PolicyService.Data;
using PolicyService.Tests;
using Testcontainers.Kafka;
using Testcontainers.PostgreSql;

[assembly: AssemblyFixture(typeof(Containers))]

namespace PolicyService.Tests;

/// <summary>One real PostgreSQL and one real Kafka for the whole test run.</summary>
public sealed class Containers : IAsyncLifetime
{
    private readonly PostgreSqlContainer postgres = new PostgreSqlBuilder("postgres:17-alpine").Build();
    private readonly KafkaContainer kafka = new KafkaBuilder("apache/kafka:4.3.2").Build();

    public string Database => postgres.GetConnectionString();

    public string Kafka => kafka.GetBootstrapAddress();

    public PolicyDb OpenDatabase()
    {
        var options = new DbContextOptionsBuilder<PolicyDb>();
        PolicyDb.Configure(options, Database);
        return new PolicyDb(options.Options);
    }

    public async ValueTask InitializeAsync()
    {
        await Task.WhenAll(postgres.StartAsync(), kafka.StartAsync());

        // Done once here, so test classes running side by side do not race to do it.
        await using (var db = OpenDatabase())
        {
            await db.Database.MigrateAsync();
            await DemoPolicies.SeedAsync(db);
        }

        // In the running application the claims service creates these. One partition keeps the order visible.
        using var admin = new AdminClientBuilder(new AdminClientConfig { BootstrapServers = Kafka }).Build();
        await admin.CreateTopicsAsync(
            new[] { "claim.approved", "payout.recorded", "claim.approved.dead" }
                .Select(name => new TopicSpecification { Name = name, NumPartitions = 1, ReplicationFactor = 1 }));
    }

    public async ValueTask DisposeAsync()
    {
        await kafka.DisposeAsync();
        await postgres.DisposeAsync();
    }
}
