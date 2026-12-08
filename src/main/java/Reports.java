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

    static final List<Report> ALL = List.of(
            new Report("Season scoring leaders",
                    "Ranks players by average points per game (at least five games played). Ties share a rank.",
                    false, """
                    SELECT DENSE_RANK() OVER (ORDER BY AVG(s.points) DESC) AS rank,
                           p.name AS player, t.name AS nba_team, COUNT(s.points) AS games,
                           ROUND(AVG(s.points),2) AS points_per_game,
                           ROUND(AVG(s.rebounds),2) AS rebounds_per_game, ROUND(AVG(s.assists),2) AS assists_per_game
                    FROM player_game_stat s JOIN player p USING(player_id)
                    JOIN nba_team t USING(nba_team_id) JOIN game g USING(game_id)
                    WHERE g.season=? AND s.fga > 0 GROUP BY p.player_id,t.name
                    HAVING COUNT(s.points)>=5 ORDER BY AVG(s.points) DESC,p.name LIMIT 100
                    """),
            new Report("Above-average scorers",
                    "Players whose season scoring average is above the average across all games played.",
                    false, """
                    SELECT p.name AS player, COUNT(s.points) AS games, ROUND(AVG(s.points),2) AS points_per_game
                    FROM player p JOIN player_game_stat s USING(player_id) JOIN game g USING(game_id)
                    WHERE g.season=? AND s.fga > 0 GROUP BY p.player_id
                    HAVING AVG(s.points) > (SELECT AVG(s2.points) FROM player_game_stat s2
                        JOIN game g2 USING(game_id) WHERE g2.season=? AND s2.fga > 0)
                    ORDER BY points_per_game DESC,p.name LIMIT 100
                    """),
            new Report("Consistent double-digit scorers",
                    "Players with at least five games played who scored 10 or more in every game they played.",
                    false, """
                    SELECT p.name AS player, COUNT(*) AS appearances, MIN(s.points) AS lowest_points,
                           ROUND(AVG(s.points),2) AS points_per_game
                    FROM player p JOIN player_game_stat s USING(player_id) JOIN game g USING(game_id)
                    WHERE g.season=? AND s.fga > 0 AND NOT EXISTS (
                        SELECT 1 FROM player_game_stat bad JOIN game bg USING(game_id)
                        WHERE bad.player_id=p.player_id AND bg.season=? AND bad.fga > 0 AND (bad.points IS NULL OR bad.points<10))
                    GROUP BY p.player_id HAVING COUNT(*)>=5 ORDER BY points_per_game DESC,p.name
                    """),
            new Report("NBA team home/away records",
                    "Wins, losses, average points scored, and average margin for each NBA team.",
                    false, """
                    WITH appearances AS (
                        SELECT home_team_id AS id,home_score AS scored,away_score AS conceded FROM game WHERE season=?
                        UNION ALL
                        SELECT away_team_id,away_score,home_score FROM game WHERE season=?
                    )
                    SELECT t.name AS nba_team,COUNT(*) AS games,
                           COUNT(*) FILTER (WHERE a.scored>a.conceded) AS wins,
                           COUNT(*) FILTER (WHERE a.scored<a.conceded) AS losses,
                           ROUND(AVG(a.scored),2) AS avg_scored,ROUND(AVG(a.scored-a.conceded),2) AS avg_margin
                    FROM appearances a JOIN nba_team t ON t.nba_team_id=a.id
                    WHERE a.scored IS NOT NULL AND a.conceded IS NOT NULL
                    GROUP BY t.nba_team_id ORDER BY wins DESC,avg_margin DESC,t.name
                    """),
            new Report("League roster capacity",
                    "Every team in the league with its owner, active players, and open roster slots.",
                    true, """
                    SELECT ft.team_id,ft.team_name,u.username AS owner,l.name AS league,l.max_roster_size,
                           COUNT(r.roster_slot_id) AS active_players,l.max_roster_size-COUNT(r.roster_slot_id) AS open_slots
                    FROM fantasy_team ft JOIN app_user u ON u.user_id=ft.owner_id JOIN league l USING(league_id)
                    LEFT JOIN roster_slot r ON r.team_id=ft.team_id AND r.date_dropped IS NULL
                    WHERE l.league_id=? GROUP BY ft.team_id,u.username,l.league_id ORDER BY active_players DESC,ft.team_name
                    """),
            new Report("Fantasy team points leaderboard",
                    "Ranks teams by NBA points scored by their players while on the roster.",
                    true, """
                    WITH slot_points AS (
                        SELECT r.roster_slot_id,r.team_id,SUM(s.points) AS points
                        FROM roster_slot r JOIN fantasy_team ft USING(team_id) JOIN league l USING(league_id)
                        JOIN player_game_stat s USING(player_id) JOIN game g USING(game_id)
                        WHERE l.league_id=? AND g.season=l.season AND g.game_date>=r.date_added
                          AND (r.date_dropped IS NULL OR g.game_date<=r.date_dropped)
                        GROUP BY r.roster_slot_id,r.team_id
                    ), totals AS (
                        SELECT ft.team_id,ft.team_name,COALESCE(SUM(sp.points),0) AS roster_points
                        FROM fantasy_team ft LEFT JOIN slot_points sp USING(team_id)
                        WHERE ft.league_id=? GROUP BY ft.team_id
                    )
                    SELECT DENSE_RANK() OVER (ORDER BY roster_points DESC) AS rank,team_name,roster_points
                    FROM totals ORDER BY rank,team_name
                    """),
            new Report("Latest games in a season",
                    "The latest 20 games in the season with home and away teams and final scores.",
                    false, """
                    SELECT g.game_date,h.name AS home_team,a.name AS away_team,g.home_score,g.away_score
                    FROM game g JOIN nba_team h ON h.nba_team_id=g.home_team_id
                    JOIN nba_team a ON a.nba_team_id=g.away_team_id
                    WHERE g.season=? ORDER BY g.game_date DESC,g.game_id DESC LIMIT 20
                    """));
                    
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
