import java.io.BufferedReader;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;

// Menu structure follows the EmbeddedSQL lab.
public class NBAExplorer {
    private final BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
    private Database database;

    private static class CanceledOperation extends RuntimeException {}

    public static void main(String[] args) {
        new NBAExplorer().start();
    }

    private void start() {
        System.out.println("\nTEAGUE TIME — NBA FANTASY EXPLORER");
        try {
            database = new Database();
            while (true) {
                System.out.println("\nMAIN MENU");
                System.out.println("1. Search records");
                System.out.println("2. Create record");
                System.out.println("3. Update record");
                System.out.println("4. Delete record");
                System.out.println("5. Player game log");
                System.out.println("6. Game box score");
                System.out.println("7. Fantasy rosters and history");
                System.out.println("8. Reports");
                System.out.println("0. Exit");
                System.out.println("Enter /cancel at any prompt to return to the main menu.");
                try {
                    int choice = readChoice(8);
                    if (choice == 0) {
                        break;
                    }
                    try (Connection db = database.open()) {
                        switch (choice) {
                            case 1:
                                searchRecords(db);
                                break;
                            case 2:
                                saveRecord(db, false);
                                break;
                            case 3:
                                saveRecord(db, true);
                                break;
                            case 4:
                                deleteRecord(db);
                                break;
                            case 5:
                                playerGameLog(db);
                                break;
                            case 6:
                                gameBoxScore(db);
                                break;
                            case 7:
                                rosterMenu(db);
                                break;
                            case 8:
                                runReport(db);
                                break;
                            default:
                                break;
                        }
                    }
                } catch (CanceledOperation e) {
                    System.out.println("Canceled.");
                } catch (SQLException | IllegalArgumentException e) {
                    System.out.println("Unable to complete operation: " + Database.explain(e));
                }
            }
        } catch (EOFException e) {
            // Ctrl-D or end of piped input exits.
        } catch (IOException e) {
            System.out.println("Unable to read input or .env: " + e.getMessage());
        } catch (IllegalArgumentException e) {
            System.out.println(Database.explain(e));
        }
        System.out.println("Goodbye.");
    }

    private Catalog.Entity chooseEntity(boolean editing) throws IOException {
        List<Catalog.Entity> entities = editing
                ? List.of(Catalog.entity("app_user"), Catalog.entity("league"), Catalog.entity("fantasy_team"))
                : Catalog.ENTITIES;
        System.out.println("\nRECORD TYPES");
        for (int i = 0; i < entities.size(); i++) {
            System.out.println((i + 1) + ". " + entities.get(i).label);
        }
        System.out.println("0. Back");
        int choice = readChoice(entities.size());
        if (choice == 0) {
            return null;
        }
        return entities.get(choice - 1);
    }

    private boolean showAvailableRecords(Connection db, Catalog.Entity entity) throws SQLException {
        if (!List.of("app_user", "league", "fantasy_team", "nba_team").contains(entity.table)) {
            return false;
        }
        System.out.println("Available " + entity.label.toLowerCase() + ":");
        printRows(Database.query(db, entity.select() + " ORDER BY e." + entity.keys.get(0)));
        return true;
    }

    private void searchRecords(Connection db) throws IOException, SQLException {
        Catalog.Entity entity = chooseEntity(false);
        if (entity == null) {
            return;
        }
        boolean listed = showAvailableRecords(db, entity);
        String term = readLine(listed
                ? "Enter a name to search (press Enter to return): "
                : "Search by name or related details (press Enter to list records): ");
        if (listed && term.isEmpty()) {
            return;
        }
        String sql = entity.select() + " WHERE " + entity.search + " ILIKE ? ORDER BY e."
                + entity.keys.get(0);
        printRows(Database.query(db, sql, "%" + term + "%"));
    }

    private void saveRecord(Connection db, boolean editing) throws IOException, SQLException {
        Catalog.Entity entity = chooseEntity(true);
        if (entity == null) {
            return;
        }
        Object[] keys = null;
        Object[] original = null;
        if (editing) {
            showAvailableRecords(db, entity);
            keys = readKeys(entity);
            Database.Rows found = Database.query(db, "SELECT * FROM " + entity.table
                    + " WHERE " + entity.where(), keys);
            if (found.values().isEmpty()) {
                System.out.println("Record not found.");
                return;
            }
            printRows(found);
            // Match stored columns to editable fields.
            original = new Object[entity.fields.length];
            for (int i = 0; i < entity.fields.length; i++) {
                for (int j = 0; j < found.columns().length; j++) {
                    if (entity.fields[i].column.equals(found.columns()[j])) {
                        original[i] = found.values().get(0)[j];
                    }
                }
            }
        }

        System.out.println("Enter IDs from the displayed lists. Required fields have *.");
        System.out.println("Enter /cancel to cancel. Use /null to clear an optional field.");
        if (editing) {
            System.out.println("Press Enter to keep the displayed value.");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < entity.fields.length; i++) {
            Catalog.Field field = entity.fields[i];
            boolean fixedKey = editing && entity.keys.contains(field.column);
            boolean fixedLeague = editing && entity.table.equals("fantasy_team")
                    && field.column.equals("league_id");
            if (fixedKey || fixedLeague) {
                values.put(field.column, original[i]);
                continue;
            }
            if (Catalog.USERS.equals(field.lookup) || Catalog.LEAGUES.equals(field.lookup)
                    || Catalog.TEAMS.equals(field.lookup)) {
                printRows(Database.query(db, field.lookup));
            }
            while (true) {
                String prompt = field.label + (field.lookup != null ? " ID" : "")
                        + (field.required ? " *" : "");
                if (editing) {
                    prompt += " [" + cell(original[i]) + "]";
                }
                String text = readLine(prompt + ": ");
                try {
                    if (editing && text.isEmpty()) {
                        values.put(field.column, original[i]);
                    } else {
                        if (text.equals("/null")) {
                            text = "";
                        }
                        values.put(field.column, field.parse(text));
                    }
                    break;
                } catch (IllegalArgumentException e) {
                    System.out.println(e.getMessage());
                }
            }
        }
        if (confirm("Save this record?")) {
            Catalog.save(db, entity, keys, values);
            System.out.println("Record saved successfully.");
        }
    }

    private Object[] readKeys(Catalog.Entity entity) throws IOException {
        Object[] keys = new Object[entity.keys.size()];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = readId(entity.keys.get(i));
        }
        return keys;
    }

    private void deleteRecord(Connection db) throws IOException, SQLException {
        Catalog.Entity entity = chooseEntity(true);
        if (entity == null) {
            return;
        }
        showAvailableRecords(db, entity);
        Object[] keys = readKeys(entity);
        Database.Rows found = Database.query(db, "SELECT * FROM " + entity.table
                + " WHERE " + entity.where(), keys);
        if (found.values().isEmpty()) {
            System.out.println("Record not found.");
            return;
        }
        printRows(found);
        if (confirm("Delete this record? Referenced records cannot be deleted.")) {
            Catalog.delete(db, entity, keys);
            System.out.println("Record deleted successfully.");
        }
    }

    private void playerGameLog(Connection db) throws IOException, SQLException {
        long playerId = readId("Player ID (find it with Search records)");
        String sql = """
                SELECT g.game_date,h.name AS home_team,a.name AS away_team,
                       s.points,s.rebounds,s.assists,s.steals,s.blocks,s.turnovers
                FROM player_game_stat s JOIN game g USING(game_id)
                JOIN nba_team h ON h.nba_team_id=g.home_team_id
                JOIN nba_team a ON a.nba_team_id=g.away_team_id
                WHERE s.player_id=? ORDER BY g.game_date DESC,g.game_id DESC LIMIT 100
                """;
        printRows(Database.query(db, sql, playerId));
    }

    private void gameBoxScore(Connection db) throws IOException, SQLException {
        long gameId = readId("Game ID (find it with Search records)");
        String sql = """
                SELECT p.name AS player,s.points,s.rebounds,s.assists,s.steals,s.blocks,s.turnovers
                FROM player_game_stat s JOIN player p USING(player_id)
                WHERE s.game_id=? ORDER BY s.points DESC NULLS LAST,p.name
                """;
        printRows(Database.query(db, sql, gameId));
    }

    private void rosterMenu(Connection db) throws IOException, SQLException {
        printRows(Database.query(db, "SELECT ft.team_id,ft.team_name,l.name AS league "
                + "FROM fantasy_team ft JOIN league l USING(league_id) ORDER BY ft.team_id"));
        long teamId = readId("Fantasy team ID");
        System.out.println("1. View roster  2. View history  3. Add player  4. Drop player  0. Back");
        switch (readChoice(4)) {
            case 1:
                showRoster(db, teamId);
                break;
            case 2:
                printRows(Database.query(db, "SELECT x.transaction_id,p.name AS player,x.type,"
                        + "x.transaction_date FROM player_transaction x JOIN player p USING(player_id) "
                        + "WHERE x.team_id=? ORDER BY x.transaction_date DESC,x.transaction_id DESC LIMIT 100",
                        teamId));
                break;
            case 3:
                long playerId = readId("Player ID (find it with Search records)");
                LocalDate added = readDate();
                if (confirm("Add player " + playerId + " to team " + teamId + " on " + added + "?")) {
                    FantasyService.addPlayer(db, teamId, playerId, added);
                    System.out.println("Player added. Membership and history saved together.");
                }
                break;
            case 4:
                showRoster(db, teamId);
                long slotId = readId("Active roster_slot_id to drop");
                LocalDate dropped = readDate();
                if (confirm("Drop slot " + slotId + " from team " + teamId + " on " + dropped + "?")) {
                    FantasyService.dropPlayer(db, teamId, slotId, dropped);
                    System.out.println("Player dropped. Membership and history saved together.");
                }
                break;
            default:
                break;
        }
    }

    private void showRoster(Connection db, long teamId) throws SQLException {
        System.out.println("Active roster:");
        printRows(Database.query(db, "SELECT r.roster_slot_id,p.name AS player,p.position,"
                + "r.date_added FROM roster_slot r JOIN player p USING(player_id) "
                + "WHERE r.team_id=? AND r.date_dropped IS NULL ORDER BY p.name LIMIT 100", teamId));
        System.out.println("Use View history to see past additions and drops.");
    }

    private void runReport(Connection db) throws IOException, SQLException {
        for (int i = 0; i < Reports.ALL.size(); i++) {
            System.out.println((i + 1) + ". " + Reports.ALL.get(i).name);
        }
        System.out.println("0. Back");
        int choice = readChoice(Reports.ALL.size());
        if (choice == 0) {
            return;
        }
        Reports.Report report = Reports.ALL.get(choice - 1);
        System.out.println(report.description);
        Object value;
        if (report.league) {
            printRows(Database.query(db, "SELECT league_id,name,season FROM league ORDER BY league_id"));
            value = readId("League ID");
        } else {
            value = readNumber("Season start year (e.g. 2024)", 0, Integer.MAX_VALUE);
        }
        printRows(Database.query(db, report.sql, Reports.parameters(report, value)));
    }

    private int readChoice(int maximum) throws IOException {
        return readNumber("Choice", 0, maximum);
    }

    private int readNumber(String label, int minimum, int maximum) throws IOException {
        while (true) {
            try {
                int value = Integer.parseInt(readLine(label + ": "));
                if (value >= minimum && value <= maximum) {
                    return value;
                }
            } catch (NumberFormatException e) {
                // Prompt again on invalid input.
            }
            System.out.println("Enter a whole number from " + minimum + " to " + maximum + ".");
        }
    }

    private long readId(String label) throws IOException {
        while (true) {
            try {
                long id = Long.parseLong(readLine(label + ": "));
                if (id > 0) {
                    return id;
                }
            } catch (NumberFormatException e) {
                // Prompt again on invalid input.
            }
            System.out.println("Enter a positive whole-number ID.");
        }
    }

    private LocalDate readDate() throws IOException {
        while (true) {
            try {
                return LocalDate.parse(readLine("Date (YYYY-MM-DD): "));
            } catch (java.time.format.DateTimeParseException e) {
                System.out.println("Enter a valid date in YYYY-MM-DD format.");
            }
        }
    }

    private boolean confirm(String prompt) throws IOException {
        return readLine(prompt + " [y/N]: ").equalsIgnoreCase("y");
    }

    private String readLine(String prompt) throws IOException {
        System.out.print(prompt);
        System.out.flush();
        String line = input.readLine();
        if (line == null) {
            throw new EOFException();
        }
        line = line.trim();
        if (line.equalsIgnoreCase("/cancel")) {
            throw new CanceledOperation();
        }
        return line;
    }

    // Size columns to fit the results.
    private void printRows(Database.Rows results) {
        if (results.values().isEmpty()) {
            System.out.println("No records found.");
            return;
        }
        int[] widths = new int[results.columns().length];
        for (int column = 0; column < widths.length; column++) {
            widths[column] = results.columns()[column].length();
            for (Object[] row : results.values()) {
                widths[column] = Math.max(widths[column], cell(row[column]).length());
            }
            System.out.printf("%-" + widths[column] + "s  ", results.columns()[column]);
        }
        System.out.println();
        for (Object[] row : results.values()) {
            for (int column = 0; column < widths.length; column++) {
                System.out.printf("%-" + widths[column] + "s  ", cell(row[column]));
            }
            System.out.println();
        }
        System.out.println(results.values().size() + " row(s).");
    }

    private String cell(Object value) {
        if (value == null) {
            return "NULL";
        }
        return value.toString().replaceAll("\\p{Cntrl}", " ");
    }
}
