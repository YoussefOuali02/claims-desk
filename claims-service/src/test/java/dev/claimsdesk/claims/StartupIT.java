package dev.claimsdesk.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** A first start, on an empty database. The health check asks only whether the port is open. */
class StartupIT extends IntegrationTest {

    @Test
    void theDemoAccountsExistByTheTimeThePortOpens() {
        var server = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        new JdbcTemplate(server).execute("create database first_start");
        String url = "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/first_start";
        var accounts = new JdbcTemplate(
                new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()));
        var atPortOpen = new AtomicLong(-1);
        ApplicationListener<WebServerInitializedEvent> portOpened = event -> atPortOpen
                .set(accounts.queryForObject("select count(*) from claims.user_account", Long.class));

        new SpringApplicationBuilder(ClaimsApplication.class)
                .listeners(portOpened)
                .run("--server.port=0",
                        "--spring.datasource.url=" + url,
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--spring.kafka.bootstrap-servers=" + KAFKA.getBootstrapServers(),
                        "--spring.kafka.listener.auto-startup=false",
                        "--app.demo-password=" + PASSWORD,
                        "--app.upload-dir=target/test-uploads")
                .close();

        assertThat(atPortOpen).hasValue(3);
    }
}
