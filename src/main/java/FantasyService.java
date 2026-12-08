import java.sql.*;
import java.time.LocalDate;

// Roster and history changes share one transaction.
final class FantasyService {
    static void addPlayer(Connection db, long teamId, long playerId, LocalDate date) throws SQLException {
        db.setAutoCommit(false);
        try {
            int rosterLimit = lockTeamAndLeague(db, teamId);
            checkRosterSpace(db, teamId, playerId, rosterLimit);
            checkPlayerFreeInLeague(db, teamId, playerId);

            String rosterSql = "INSERT INTO roster_slot (team_id, player_id, date_added) VALUES (?, ?, ?)";
            try (PreparedStatement statement = Database.prepare(db, rosterSql,
                    teamId, playerId, Date.valueOf(date))) {
                statement.executeUpdate();
            }

            addHistory(db, teamId, playerId, "add", date);
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
    }

    private static int lockTeamAndLeague(Connection db, long teamId) throws SQLException {
        long leagueId;
        String teamSql = "SELECT league_id FROM fantasy_team WHERE team_id=?";
        try (PreparedStatement statement = Database.prepare(db, teamSql, teamId);
                ResultSet results = statement.executeQuery()) {
            if (!results.next()) {
                throw new IllegalArgumentException("The team no longer exists.");
            }
            leagueId = results.getLong("league_id");
        }

        // Lock the league while checking roster capacity.
        int rosterLimit;
        String leagueSql = "SELECT max_roster_size FROM league WHERE league_id=? FOR UPDATE";
        try (PreparedStatement statement = Database.prepare(db, leagueSql, leagueId);
                ResultSet results = statement.executeQuery()) {
            if (!results.next()) {
                throw new IllegalArgumentException("The league no longer exists.");
            }
            rosterLimit = results.getInt("max_roster_size");
        }

        try (PreparedStatement statement = Database.prepare(db, teamSql + " FOR UPDATE", teamId);
                ResultSet results = statement.executeQuery()) {
            if (!results.next() || results.getLong("league_id") != leagueId) {
                throw new IllegalArgumentException("The team changed. Refresh and try again.");
            }
        }
        return rosterLimit;
    }

    private static void checkRosterSpace(Connection db, long teamId, long playerId,
            int rosterLimit) throws SQLException {
        String sql = "SELECT player_id FROM roster_slot WHERE team_id=? AND date_dropped IS NULL";
        int activePlayers = 0;
        try (PreparedStatement statement = Database.prepare(db, sql, teamId);
                ResultSet results = statement.executeQuery()) {
            while (results.next()) {
                if (results.getLong("player_id") == playerId) {
                    throw new IllegalArgumentException("This player is already on the team's active roster.");
                }
                activePlayers++;
            }
        }
        if (activePlayers >= rosterLimit) {
            throw new IllegalArgumentException(
                    "The roster is full. Drop a player or increase the league's roster limit.");
        }
    }

    // Business rule: a player can be on at most one active team per league.
    private static void checkPlayerFreeInLeague(Connection db, long teamId, long playerId) throws SQLException {
        String sql = "SELECT ft.team_name FROM roster_slot r JOIN fantasy_team ft ON ft.team_id=r.team_id "
                + "WHERE r.player_id=? AND r.date_dropped IS NULL AND r.team_id<>? "
                + "AND ft.league_id=(SELECT league_id FROM fantasy_team WHERE team_id=?)";
        try (PreparedStatement statement = Database.prepare(db, sql, playerId, teamId, teamId);
                ResultSet results = statement.executeQuery()) {
            if (results.next()) {
                throw new IllegalArgumentException("This player is already on "
                        + results.getString("team_name") + " in this league. Drop them there first.");
            }
        }
    }

    static void dropPlayer(Connection db, long teamId, long slotId, LocalDate date) throws SQLException {
        db.setAutoCommit(false);
        try {
            try (PreparedStatement statement = Database.prepare(db,
                    "SELECT team_id FROM fantasy_team WHERE team_id=? FOR UPDATE", teamId);
                    ResultSet results = statement.executeQuery()) {
                if (!results.next()) {
                    throw new IllegalArgumentException("The team no longer exists.");
                }
            }

            String slotSql = "SELECT player_id, date_added FROM roster_slot "
                    + "WHERE roster_slot_id=? AND team_id=? AND date_dropped IS NULL FOR UPDATE";
            long playerId;
            try (PreparedStatement statement = Database.prepare(db, slotSql, slotId, teamId);
                    ResultSet results = statement.executeQuery()) {
                if (!results.next()) {
                    throw new IllegalArgumentException(
                            "Select an active roster slot; this player may already have been dropped.");
                }
                playerId = results.getLong("player_id");
                LocalDate dateAdded = results.getDate("date_added").toLocalDate();
                if (date.isBefore(dateAdded)) {
                    throw new IllegalArgumentException("Drop date cannot be before the date added.");
                }
            }

            String updateSql = "UPDATE roster_slot SET date_dropped=? WHERE roster_slot_id=?";
            try (PreparedStatement statement = Database.prepare(db, updateSql, Date.valueOf(date), slotId)) {
                statement.executeUpdate();
            }

            addHistory(db, teamId, playerId, "drop", date);
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
    }

    private static void addHistory(Connection db, long teamId, long playerId,
            String type, LocalDate date) throws SQLException {
        String sql = "INSERT INTO player_transaction (team_id, player_id, type, transaction_date) "
                + "VALUES (?, ?, ?, ?::date)";
        try (PreparedStatement statement = Database.prepare(db, sql,
                teamId, playerId, type, Date.valueOf(date))) {
            statement.executeUpdate();
        }
    }
}
