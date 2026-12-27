using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace PolicyService.Data.Migrations;

/// <inheritdoc />
public partial class _20261227200128_CreatePolicies : Migration
{
    /// <inheritdoc />
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.EnsureSchema(
            name: "policies");

        migrationBuilder.CreateTable(
            name: "policy",
            schema: "policies",
            columns: table => new
            {
                number = table.Column<string>(type: "text", nullable: false),
                holder = table.Column<string>(type: "text", nullable: false),
                address = table.Column<string>(type: "text", nullable: false),
                start_date = table.Column<DateOnly>(type: "date", nullable: false),
                end_date = table.Column<DateOnly>(type: "date", nullable: false),
                excess = table.Column<decimal>(type: "numeric(12,2)", precision: 12, scale: 2, nullable: false),
                cover_limit = table.Column<decimal>(type: "numeric(12,2)", precision: 12, scale: 2, nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("PK_policy", x => x.number);
            });

        migrationBuilder.CreateIndex(
            name: "IX_policy_holder",
            schema: "policies",
            table: "policy",
            column: "holder");
    }

    /// <inheritdoc />
    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(
            name: "policy",
            schema: "policies");
    }
}
