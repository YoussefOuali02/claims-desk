using Testcontainers.PostgreSql;
using PolicyService.Tests;

[assembly: AssemblyFixture(typeof(Containers))]

namespace PolicyService.Tests;

/// <summary>One real PostgreSQL for the whole test run.</summary>
public sealed class Containers : IAsyncLifetime
{
    private readonly PostgreSqlContainer postgres = new PostgreSqlBuilder("postgres:17-alpine").Build();

    public string Database => postgres.GetConnectionString();

    public async ValueTask InitializeAsync() => await postgres.StartAsync();

    public async ValueTask DisposeAsync() => await postgres.DisposeAsync();
}
