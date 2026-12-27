using Microsoft.EntityFrameworkCore;
using PolicyService.Api;
using PolicyService.Data;

var builder = WebApplication.CreateBuilder(args);
builder.Services.AddDbContext<PolicyDb>((services, options) =>
    PolicyDb.Configure(options, services.GetRequiredService<IConfiguration>().GetConnectionString("Policies")!));

var app = builder.Build();

await using (var scope = app.Services.CreateAsyncScope())
{
    var db = scope.ServiceProvider.GetRequiredService<PolicyDb>();
    await db.Database.MigrateAsync();
    await DemoPolicies.SeedAsync(db);
}

app.UseServiceToken();
app.MapPolicyEndpoints();
app.Run();
