using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace PolicyService.Data.Migrations;

/// <inheritdoc />
public partial class _20261227200331_AddPayouts : Migration
{
    /// <inheritdoc />
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.CreateTable(
            name: "payout",
            schema: "policies",
            columns: table => new
            {
                claim_id = table.Column<long>(type: "bigint", nullable: false),
                policy_number = table.Column<string>(type: "text", nullable: false),
                approved_amount = table.Column<decimal>(type: "numeric(12,2)", precision: 12, scale: 2, nullable: false),
                excess = table.Column<decimal>(type: "numeric(12,2)", precision: 12, scale: 2, nullable: false),
                cover_limit = table.Column<decimal>(type: "numeric(12,2)", precision: 12, scale: 2, nullable: false),
                amount = table.Column<decimal>(type: "numeric(12,2)", precision: 12, scale: 2, nullable: false),
                recorded_at = table.Column<DateTime>(type: "timestamp with time zone", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("PK_payout", x => x.claim_id);
            });
    }

    /// <inheritdoc />
    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(
            name: "payout",
            schema: "policies");
    }
}
