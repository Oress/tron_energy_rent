package org.ipan.nrgyrent.dashboard;

import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

import java.sql.DriverManager;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

class DashboardMigrationTest {

    @Test
    void addsPasswordColumnsAndCreatesDashboardSessionsTable() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:dashmig14;MODE=PostgreSQL;NON_KEYWORDS=VALUE", "sa", "")) {
            var stmt = connection.createStatement();
            stmt.execute("create table nrg_users (telegram_id bigint primary key, telegram_username varchar(255), role varchar(32))");
            stmt.execute("insert into nrg_users values (1001, 'admin_user', 'ADMIN')");

            try (var liquibase = new Liquibase("db/changelog/changelog-1.4.xml",
                    new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
                liquibase.update(new Contexts(), new LabelExpression());

                var userRow = stmt.executeQuery("select dashboard_password_hash, dashboard_password_updated_at from nrg_users where telegram_id = 1001");
                assertTrue(userRow.next());
                assertNull(userRow.getString(1));
                assertNull(userRow.getTimestamp(2));

                stmt.execute("""
                        insert into nrg_dashboard_sessions (token_hash, user_id, created_at, expires_at, last_seen_at, user_agent, ip_address)
                        values ('aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 1001, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'Mozilla', '127.0.0.1')
                        """);

                assertThrows(SQLException.class, () -> stmt.execute("""
                        insert into nrg_dashboard_sessions (token_hash, user_id, created_at, expires_at, last_seen_at)
                        values ('bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb', 999999, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                        """));

                stmt.execute("delete from nrg_users where telegram_id = 1001");
                var remaining = stmt.executeQuery("select count(*) from nrg_dashboard_sessions");
                assertTrue(remaining.next());
                assertEquals(0, remaining.getInt(1));
            }
        }
    }
}
