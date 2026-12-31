package io.printfarm.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

record TestDatabase(String url,
                    String username,
                    String password) {

    Connection open(String schema) {
        // The container URL can already have query parameters. Keep the schema independent of them.
        var properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        properties.setProperty("currentSchema", schema);
        try {
            var connection = DriverManager.getConnection(url, properties);
            return verifySchema(connection, schema);
        } catch (SQLException failure) {
            throw new IllegalStateException("Failed to open PostgreSQL schema " + schema, failure);
        }
    }

    private Connection verifySchema(Connection connection, String expected) throws SQLException {
        try {
            String actual = connection.getSchema();
            if (!expected.equals(actual)) {
                throw new SQLException("Expected PostgreSQL schema " + expected + " but connected to " + actual);
            }
            return connection;
        } catch (SQLException failure) {
            try (connection) {
                throw failure;
            }
        }
    }

    void drop(String schema) throws SQLException {
        try (var connection = open("public"); var sql = connection.createStatement()) {
            sql.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }
}
