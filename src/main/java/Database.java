import java.io.IOException;
import java.nio.file.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

final class Database {
    private final String url;
    private final Properties properties = new Properties();

    Database() throws IOException {
        Map<String, String> config = new HashMap<>();
        Path file = Path.of(".env");
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file)) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#") || !line.contains("="))
                    continue;
                String[] pair = line.split("=", 2);
                String value = pair[1].trim();
                if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'"))))
                    value = value.substring(1, value.length() - 1);
                config.put(pair[0].trim(), value);
            }
        }
        config.putAll(System.getenv());
        String raw = config.getOrDefault("DATABASE_URL", "");
        if (raw.startsWith("jdbc:postgresql:")) {
            url = raw;
        } else if (raw.startsWith("postgres://") || raw.startsWith("postgresql://")) {
            URI uri = URI.create(raw);
            if (uri.getRawUserInfo() != null) {
                String[] credentials = uri.getRawUserInfo().split(":", 2);
                properties.setProperty("user", decode(credentials[0]));
                if (credentials.length == 2)
                    properties.setProperty("password", decode(credentials[1]));
            }
            url = "jdbc:postgresql://" + uri.getHost() + (uri.getPort() < 0 ? "" : ":" + uri.getPort())
                    + uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
        } else if (!raw.isBlank()) {
            throw new IllegalArgumentException(
                    "DATABASE_URL must start with postgresql://, postgres:// or jdbc:postgresql://.");
        } else {
            url = "jdbc:postgresql://" + config.getOrDefault("POSTGRES_HOST", "localhost") + ":"
                    + config.getOrDefault("POSTGRES_PORT", "5432") + "/" + config.getOrDefault("POSTGRES_DB", "nba");
        }
        if (!properties.containsKey("user") && config.containsKey("POSTGRES_USER"))
            properties.setProperty("user", config.get("POSTGRES_USER"));
        if (!properties.containsKey("password") && config.containsKey("POSTGRES_PASSWORD"))
            properties.setProperty("password", config.get("POSTGRES_PASSWORD"));
        properties.setProperty("connectTimeout", "10");
        properties.setProperty("socketTimeout", "45");
        properties.setProperty("ApplicationName", "CS166 NBA Explorer");
        if (config.containsKey("DB_SCHEMA"))
            properties.setProperty("currentSchema", config.get("DB_SCHEMA"));
    }

    private static String decode(String value) {
        return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    Connection open() throws SQLException {
        return DriverManager.getConnection(url, properties);
    }

    static PreparedStatement prepare(Connection db, String sql, Object... args) throws SQLException {
        PreparedStatement ps = db.prepareStatement(sql);
        ps.setQueryTimeout(30);
        for (int i = 0; i < args.length; i++)
            ps.setObject(i + 1, args[i]);
        return ps;
    }

    record Rows(String[] columns, List<Object[]> values) {
    }

    static Rows query(Connection db, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(db, sql, args); ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            String[] columns = new String[meta.getColumnCount()];
            for (int i = 0; i < columns.length; i++)
                columns[i] = meta.getColumnLabel(i + 1);
            List<Object[]> rows = new ArrayList<>();
            while (rs.next()) {
                Object[] row = new Object[columns.length];
                for (int i = 0; i < row.length; i++)
                    row[i] = rs.getObject(i + 1);
                rows.add(row);
            }
            return new Rows(columns, rows);
        }
    }

    // Translate PostgreSQL SQLSTATE codes into user messages.
    static String explain(Throwable error) {
        if (error instanceof SQLException sql) {
            String state = sql.getSQLState() == null ? "" : sql.getSQLState();
            return switch (state) {
                case "23505" ->
                    "A record with that unique value already exists. Use a different username, email, or external ID.";
                case "23503" ->
                    "A referenced record is missing, or this record is still used by another table. Refresh your choices; remove dependent records before deleting.";
                case "23502" -> "A required value is missing. Complete all required fields.";
                case "23514" ->
                    "This value violates a database rule. Check scores, roster size, dates, and team choices.";
                case "40001", "40P01", "55P03" ->
                    "Another operation changed or locked these records. Refresh and try again.";
                case "42P01", "42703" ->
                    "The database schema is missing or incompatible. Load schema.sql and the sample data using README.md.";
                case "57014" -> "The query timed out. Narrow your search and try again.";
                default -> state.startsWith("08") || state.startsWith("28") || state.equals("3D000")
                        ? "Could not connect to PostgreSQL. Check .env, network access, database name, and credentials; then retry."
                        : "Database operation failed (SQLSTATE " + state
                                + "). Check the schema and connection, then retry.";
            };
        }
        return error.getMessage() == null ? "The operation could not be completed." : error.getMessage();
    }
}
