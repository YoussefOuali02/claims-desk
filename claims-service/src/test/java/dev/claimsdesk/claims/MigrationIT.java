package dev.claimsdesk.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.time.LocalDate;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** The migrations on a database that already holds claims, which the other tests never have. */
class MigrationIT extends IntegrationTest {

    @Test
    void movingPoliciesAwayKeepsWhatEachClaimWasFiledAgainst() {
        String schema = "before_the_move";
        var source = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var flyway = Flyway.configure().dataSource(source).schemas(schema).defaultSchema(schema);
        flyway.target("3").load().migrate();
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                insert into before_the_move.user_account (username, password_hash, role)
                    values ('someone', 'x', 'CUSTOMER');
                insert into before_the_move.policy (number, holder_id, address, start_date, end_date)
                    values ('HOME-7', 1, '7 Made-up Road', '2026-01-01', '2027-12-31');
                insert into before_the_move.claim (policy_id, owner_id, incident_date, description,
                        claimed_amount, status, created_at, version)
                    values (1, 1, '2026-06-01', 'A leak', 100, 'SUBMITTED', now(), 0)""");

        flyway.target(MigrationVersion.LATEST).load().migrate();

        var claim = jdbc.queryForMap("""
                select policy_number, policy_address, policy_start, policy_end
                from before_the_move.claim""");
        assertThat(claim.get("policy_number")).isEqualTo("HOME-7");
        assertThat(claim.get("policy_address")).isEqualTo("7 Made-up Road");
        assertThat(claim.get("policy_start")).isEqualTo(Date.valueOf(LocalDate.of(2026, 1, 1)));
        assertThat(claim.get("policy_end")).isEqualTo(Date.valueOf(LocalDate.of(2027, 12, 31)));
        assertThat(jdbc.queryForObject("select to_regclass('before_the_move.policy')::text", String.class))
                .isNull();
    }
}
