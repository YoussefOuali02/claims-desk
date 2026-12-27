using Microsoft.EntityFrameworkCore;
using PolicyService.Domain;

namespace PolicyService.Data;

/// <summary>Everything this service stores, in its own schema of the shared PostgreSQL.</summary>
public class PolicyDb(DbContextOptions<PolicyDb> options) : DbContext(options)
{
    public const string Schema = "policies";

    public DbSet<Policy> Policies => Set<Policy>();

    public static void Configure(DbContextOptionsBuilder options, string connectionString) =>
        // The migration history goes in our schema too: the service's login may not write anywhere else.
        options.UseNpgsql(connectionString, npgsql => npgsql.MigrationsHistoryTable("__EFMigrationsHistory", Schema));

    protected override void OnModelCreating(ModelBuilder model)
    {
        model.HasDefaultSchema(Schema);
        model.Entity<Policy>(policy =>
        {
            policy.ToTable("policy");
            policy.HasKey(p => p.Number);
            policy.Property(p => p.Number).HasColumnName("number");
            policy.Property(p => p.Holder).HasColumnName("holder");
            policy.Property(p => p.Address).HasColumnName("address");
            policy.Property(p => p.StartDate).HasColumnName("start_date");
            policy.Property(p => p.EndDate).HasColumnName("end_date");
            policy.Property(p => p.Excess).HasColumnName("excess").HasPrecision(12, 2);
            policy.Property(p => p.CoverLimit).HasColumnName("cover_limit").HasPrecision(12, 2);
            policy.HasIndex(p => p.Holder);
        });
    }
}
