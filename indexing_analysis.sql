-- Part E: indexing/performance analysis
-- both queries use EXPLAIN ANALYZE before/after creating its index
-- run after loading database \i indexing_analysis.sql

-- update table stats so planner's row estimates are accurate
ANALYZE;

-- query 1: Game box score (menu option 6). Filters player_game_stat (46k rows) by game_id
-- run box score query on game 500, time it without index (full table scan)
-- without index:
DROP INDEX IF EXISTS player_game_stat_game_idx;
EXPLAIN ANALYZE
SELECT p.name AS player,s.points,s.rebounds,s.assists,s.steals,s.blocks,s.turnovers
FROM player_game_stat s JOIN player p USING(player_id)
WHERE s.game_id=500 ORDER BY s.points DESC NULLS LAST,p.name;

-- create index on game_id so can jump straight to one game's rows
-- with index:
CREATE INDEX player_game_stat_game_idx ON player_game_stat (game_id);
EXPLAIN ANALYZE
SELECT p.name AS player,s.points,s.rebounds,s.assists,s.steals,s.blocks,s.turnovers
FROM player_game_stat s JOIN player p USING(player_id)
WHERE s.game_id=500 ORDER BY s.points DESC NULLS LAST,p.name;


-- query 2: Latest games in a season (report 7, query 7 in queries.sql). Filters game by season and sorts by game_date
-- runs the latest games query without index (full scan and sorts by date, keeps top 20)
-- without index:
DROP INDEX IF EXISTS game_season_date_idx;
EXPLAIN ANALYZE
SELECT g.game_date,h.name AS home_team,a.name AS away_team,g.home_score,g.away_score
FROM game g JOIN nba_team h ON h.nba_team_id=g.home_team_id
JOIN nba_team a ON a.nba_team_id=g.away_team_id
WHERE g.season=2024 ORDER BY g.game_date DESC,g.game_id DESC LIMIT 20;

-- creates index on (season, game_date) so games are already in date order
-- reads 20 newest games straight from the index, no full scan, small sort to break date ties
-- with index:
CREATE INDEX game_season_date_idx ON game (season, game_date);
EXPLAIN ANALYZE
SELECT g.game_date,h.name AS home_team,a.name AS away_team,g.home_score,g.away_score
FROM game g JOIN nba_team h ON h.nba_team_id=g.home_team_id
JOIN nba_team a ON a.nba_team_id=g.away_team_id
WHERE g.season=2024 ORDER BY g.game_date DESC,g.game_id DESC LIMIT 20;