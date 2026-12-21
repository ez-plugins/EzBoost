package com.skyblockexp.ezboost.storage;

import java.sql.Driver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JdbcDriverTest {
    @Test
    void configuredDriversAcceptTheirJdbcUrls() throws Exception {
        assertDriver("org.sqlite.JDBC", "jdbc:sqlite:test.db");
        assertDriver("org.postgresql.Driver", "jdbc:postgresql://localhost/ezboost");
        assertDriver("com.mysql.cj.jdbc.Driver", "jdbc:mysql://localhost/ezboost");
        assertDriver("org.mariadb.jdbc.Driver", "jdbc:mariadb://localhost/ezboost");
    }

    private void assertDriver(String className, String url) throws Exception {
        Driver driver = (Driver) Class.forName(className).getDeclaredConstructor().newInstance();
        assertTrue(driver.acceptsURL(url), className);
    }
}
