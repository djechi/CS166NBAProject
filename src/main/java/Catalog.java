import java.sql.*;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.*;

final class Catalog {
    static class Field {
        final String column;
        final String label;
        final String type;
        final boolean required;
        final int max;
        final String lookup;

        Field(String column, String label, String type, boolean required, int max, String lookup) {
            this.column = column;
            this.label = label;
            this.type = type;
            this.required = required;
            this.max = max;
            this.lookup = lookup;
        }

        Object parse(String text) {
            text = text.trim();
            if (text.isEmpty()) {
                if (required) {
                    throw new IllegalArgumentException(label + " is required.");
                }
                return null;
            }

            try {
                if (type.equals("id")) {
                    long value = Long.parseLong(text);
                    if (value <= 0) {
                        throw new NumberFormatException();
                    }
                    return value;
                }
                if (type.equals("int")) {
                    int value = Integer.parseInt(text);
                    if (value < 0) {
                        throw new NumberFormatException();
                    }
                    return value;
                }
                if (type.equals("date")) {
                    return java.sql.Date.valueOf(LocalDate.parse(text));
                }
            } catch (NumberFormatException e) {
                if (type.equals("id")) {
                    throw new IllegalArgumentException(label + " must be a positive ID.");
                }
                throw new IllegalArgumentException(label + " must be a nonnegative whole number.");
            } catch (DateTimeException e) {
                throw new IllegalArgumentException(label + " must be a valid date in YYYY-MM-DD format.");
            }

            if (text.length() > max) {
                throw new IllegalArgumentException(label + " must be at most " + max + " characters.");
            }
            if (column.equals("email") && !text.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
                throw new IllegalArgumentException("Enter a valid email address.");
            }
            return text;
        }
    }

    static class Entity {
        final String label;
        final String table;
        final List<String> keys;
        final String search;
        final String joins;
        final String extra;
        final Field[] fields;

        Entity(String label, String table, List<String> keys, String search,
                String joins, String extra, Field... fields) {
            this.label = label;
            this.table = table;
            this.keys = keys;
            this.search = search;
            this.joins = joins;
            this.extra = extra;
            this.fields = fields;
        }

        @Override
        public String toString() {
            return label;
        }

        String select() {
            return "SELECT e.*" + extra + " FROM " + table + " e " + joins;
        }

        String where() {
            List<String> conditions = new ArrayList<>();
            for (String key : keys) {
                conditions.add(key + "=?");
            }
            return String.join(" AND ", conditions);
        }
    }

    static Field text(String column, String label, boolean required, int max) {
        return new Field(column, label, "text", required, max, null);
    }

    static Field number(String column, String label, boolean required) {
        return new Field(column, label, "int", required, 0, null);
    }

    static Field id(String column, String label, String lookup) {
        return new Field(column, label, "id", true, 0, lookup);
    }

    static Field date(String column, String label) {
        return new Field(column, label, "date", true, 0, null);
    }

    static Field external() {
        return new Field("external_id", "External API ID", "id", false, 0, null);
    }

    static final String USERS = "SELECT user_id, username FROM app_user ORDER BY username";
    static final String LEAGUES = "SELECT league_id, name || ' (' || season || ')' FROM league ORDER BY name";
    static final String TEAMS = "SELECT nba_team_id, name FROM nba_team ORDER BY name";
    static final List<Entity> ENTITIES = List.of(
            new Entity("Users", "app_user", List.of("user_id"), "e.username || ' ' || e.email", "", "",
                    text("username", "Username", true, 255),
                    text("email", "Email", true, 320)),
            new Entity("Leagues", "league", List.of("league_id"), "e.name || ' ' || e.season || ' ' || u.username",
                    "JOIN app_user u ON u.user_id=e.commissioner_id", ", u.username AS commissioner",
                    text("name", "League name", true, 255),
                    number("season", "Season start year", true),
                    number("max_roster_size", "Maximum roster size", true),
                    id("commissioner_id", "Commissioner", USERS)),
            new Entity("Fantasy teams", "fantasy_team", List.of("team_id"),
                    "e.team_name || ' ' || l.name || ' ' || u.username",
                    "JOIN league l ON l.league_id=e.league_id JOIN app_user u ON u.user_id=e.owner_id",
                    ", l.name AS league, u.username AS owner",
                    text("team_name", "Team name", true, 255),
                    id("league_id", "League", LEAGUES),
                    id("owner_id", "Owner", USERS)),
            new Entity("NBA teams", "nba_team", List.of("nba_team_id"), "concat_ws(' ',e.name,e.city,e.conference)", "",
                    "",
                    text("name", "Team name", true, 255),
                    text("city", "City", false, 100),
                    text("conference", "Conference", false, 20),
                    external()),
            new Entity("Players", "player", List.of("player_id"), "concat_ws(' ',e.name,e.position,t.name,e.status)",
                    "JOIN nba_team t ON t.nba_team_id=e.nba_team_id", ", t.name AS nba_team",
                    text("name", "Player name", true, 255),
                    text("position", "Position", false, 255),
                    id("nba_team_id", "NBA team", TEAMS),
                    text("height", "Height", false, 16),
                    text("status", "Status", false, 32),
                    external()),
            new Entity("Games", "game", List.of("game_id"),
                    "e.game_date || ' ' || e.season || ' ' || h.name || ' ' || a.name",
                    "JOIN nba_team h ON h.nba_team_id=e.home_team_id JOIN nba_team a ON a.nba_team_id=e.away_team_id",
                    ", h.name AS home_team, a.name AS away_team",
                    date("game_date", "Game date"),
                    number("season", "Season start year", true),
                    id("home_team_id", "Home team", TEAMS),
                    id("away_team_id", "Away team", TEAMS),
                    number("home_score", "Home score", false),
                    number("away_score", "Away score", false),
                    external()),
            new Entity("Game statistics", "player_game_stat", List.of("player_id", "game_id"),
                    "p.name || ' ' || g.game_date || ' ' || g.season",
                    "JOIN player p ON p.player_id=e.player_id JOIN game g ON g.game_id=e.game_id",
                    ", p.name AS player, g.game_date",
                    id("player_id", "Player", "SELECT player_id,name FROM player ORDER BY name"),
                    id("game_id", "Game",
                            "SELECT g.game_id, g.game_date || ' • ' || h.name || ' vs ' || a.name FROM game g JOIN nba_team h ON h.nba_team_id=g.home_team_id JOIN nba_team a ON a.nba_team_id=g.away_team_id ORDER BY g.game_date DESC"),
                    number("points", "Points", false),
                    number("rebounds", "Rebounds", false),
                    number("assists", "Assists", false),
                    number("steals", "Steals", false),
                    number("blocks", "Blocks", false),
                    number("turnovers", "Turnovers", false),
                    number("fgm", "Field goals made", false),
                    number("fga", "Field goals attempted", false),
                    number("off_rebs", "Offensive rebounds", false),
                    number("def_rebs", "Defensive rebounds", false),
                    number("three_ptrs_made", "Threes made", false),
                    number("three_ptrs_atmpt", "Threes attempted", false),
                    external()));

    static Entity entity(String table) {
        for (Entity entity : ENTITIES) {
            if (entity.table.equals(table)) {
                return entity;
            }
        }
        throw new IllegalArgumentException("Unknown table: " + table);
    }

    // Null oldKeys means insert; otherwise update the matching primary key.
    static void save(Connection db, Entity entity, Object[] oldKeys,
            Map<String, Object> values) throws SQLException {
        for (Field field : entity.fields) {
            if (field.required && values.get(field.column) == null) {
                throw new IllegalArgumentException(field.label + " is required.");
            }
        }

        db.setAutoCommit(false);
        try {
            checkBusinessRules(db, entity, oldKeys, values);
            saveRecord(db, entity, oldKeys, values);
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
    }

    private static void checkBusinessRules(Connection db, Entity entity, Object[] oldKeys,
            Map<String, Object> values) throws SQLException {
        if (entity.table.equals("league")) {
            int limit = (Integer) values.get("max_roster_size");
            if (limit <= 0) {
                throw new IllegalArgumentException("Maximum roster size must be positive.");
            }
            if (oldKeys != null) {
                // Share the league lock with roster additions.
                Database.query(db, "SELECT league_id FROM league WHERE league_id=? FOR UPDATE", oldKeys);
                String sql = "SELECT ft.team_id FROM fantasy_team ft "
                        + "JOIN roster_slot r ON r.team_id=ft.team_id AND r.date_dropped IS NULL "
                        + "WHERE ft.league_id=? GROUP BY ft.team_id HAVING COUNT(*) > ?";
                Database.Rows overfull = Database.query(db, sql, oldKeys[0], limit);
                if (!overfull.values().isEmpty()) {
                    throw new IllegalArgumentException(
                            "The new roster limit is smaller than an existing active roster. Drop players first.");
                }
            }
        }

        if (entity.table.equals("fantasy_team") && oldKeys != null) {
            // Keep the league fixed to preserve roster history.
            String sql = "SELECT league_id FROM fantasy_team WHERE team_id=? FOR UPDATE";
            try (PreparedStatement statement = Database.prepare(db, sql, oldKeys);
                    ResultSet results = statement.executeQuery()) {
                long newLeague = ((Number) values.get("league_id")).longValue();
                if (results.next() && results.getLong("league_id") != newLeague) {
                    throw new IllegalArgumentException(
                            "A team's league cannot be changed. Create a new team in the destination league.");
                }
            }
        }
    }

    private static void saveRecord(Connection db, Entity entity, Object[] oldKeys,
            Map<String, Object> values) throws SQLException {
        List<String> columns = new ArrayList<>();
        List<String> placeholders = new ArrayList<>();
        List<String> assignments = new ArrayList<>();
        List<Object> arguments = new ArrayList<>();

        for (Field field : entity.fields) {
            columns.add(field.column);
            placeholders.add("?");
            assignments.add(field.column + "=?");
            arguments.add(values.get(field.column));
        }

        // SQL identifiers come from ENTITIES; user values are bound parameters.
        String sql;
        if (oldKeys == null) {
            sql = "INSERT INTO " + entity.table + " (" + String.join(", ", columns) + ") "
                    + "VALUES (" + String.join(", ", placeholders) + ")";
        } else {
            sql = "UPDATE " + entity.table + " SET " + String.join(", ", assignments)
                    + " WHERE " + entity.where();
            for (Object key : oldKeys) {
                arguments.add(key);
            }
        }

        try (PreparedStatement statement = Database.prepare(db, sql, arguments.toArray())) {
            if (statement.executeUpdate() != 1) {
                throw new IllegalArgumentException("This record no longer exists. Refresh the table.");
            }
        }
    }

    static void delete(Connection db, Entity entity, Object[] keys) throws SQLException {
        String sql = "DELETE FROM " + entity.table + " WHERE " + entity.where();
        try (PreparedStatement statement = Database.prepare(db, sql, keys)) {
            if (statement.executeUpdate() != 1) {
                throw new IllegalArgumentException("This record no longer exists. Refresh the table.");
            }
        }
    }
}
