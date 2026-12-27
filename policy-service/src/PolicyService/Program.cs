using Microsoft.EntityFrameworkCore;
using PolicyService.Api;
using PolicyService.Data;
using PolicyService.Messaging;

var builder = WebApplication.CreateBuilder(args);
builder.Services.AddDbContext<PolicyDb>((services, options) =>
    PolicyDb.Configure(options, services.GetRequiredService<IConfiguration>().GetConnectionString("Policies")!));
var recordsPayouts = !string.IsNullOrWhiteSpace(builder.Configuration["KAFKA_BOOTSTRAP"]);
if (recordsPayouts)
{
    builder.Services.AddHostedService<PayoutWorker>();
}

var app = builder.Build();

await using (var scope = app.Services.CreateAsyncScope())
{
    var db = scope.ServiceProvider.GetRequiredService<PolicyDb>();
    await db.Database.MigrateAsync();
    await DemoPolicies.SeedAsync(db);
}

if (!recordsPayouts)
{
    app.Logger.LogWarning("KAFKA_BOOTSTRAP is not set: approved claims are not paid out");
}

app.UseServiceToken();
app.MapPolicyEndpoints();
app.Run();
