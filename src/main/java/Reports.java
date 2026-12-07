import java.util.List;

final class Reports {
    static class Report {
        final String name;
        final String description;
        final boolean league; // true = league ID input; false = season input
        final String sql;

        Report(String name, String description, boolean league, String sql) {
            this.name = name;
            this.description = description;
            this.league = league;
            this.sql = sql;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static final List<Report> ALL = List.of();

    // Bind the selected value to each placeholder.
    static Object[] parameters(Report report, Object value) {
        int count = 0;
        for (int i = 0; i < report.sql.length(); i++) {
            if (report.sql.charAt(i) == '?') {
                count++;
            }
        }

        Object[] arguments = new Object[count];
        for (int i = 0; i < count; i++) {
            arguments[i] = value;
        }
        return arguments;
    }
}
