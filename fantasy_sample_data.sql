-- Small synthetic fantasy dataset. Run after schema.sql and after loading NBA players.
-- The script uses the first 11 player IDs already in the player table.
BEGIN;

DO $check_players$
BEGIN
    IF (SELECT COUNT(*) FROM public.player) < 11 THEN
        RAISE EXCEPTION 'Load at least 11 NBA players before running fantasy_sample_data.sql';
    END IF;
END
$check_players$;

INSERT INTO public.app_user (username, email)
VALUES
    ('demo_commissioner', 'commissioner@example.test'),
    ('demo_alex', 'alex@example.test'),
    ('demo_jamie', 'jamie@example.test'),
    ('demo_taylor', 'taylor@example.test')
ON CONFLICT (username) DO NOTHING;

INSERT INTO public.league (name, season, max_roster_size, commissioner_id)
SELECT 'CS166 Demo League', 2024, 5, u.user_id
FROM public.app_user AS u
WHERE u.username = 'demo_commissioner'
  AND NOT EXISTS (
      SELECT 1
      FROM public.league AS l
      WHERE l.name = 'CS166 Demo League' AND l.season = 2024
  );

INSERT INTO public.fantasy_team (team_name, league_id, owner_id)
SELECT demo.team_name, l.league_id, u.user_id
FROM (
    VALUES
        ('Demo Team Alpha', 'demo_commissioner'),
        ('Demo Team Beta', 'demo_alex'),
        ('Demo Team Gamma', 'demo_jamie'),
        ('Demo Team Delta', 'demo_taylor')
) AS demo (team_name, owner_username)
JOIN public.app_user AS u ON u.username = demo.owner_username
JOIN public.league AS l ON l.name = 'CS166 Demo League' AND l.season = 2024
WHERE NOT EXISTS (
    SELECT 1
    FROM public.fantasy_team AS ft
    WHERE ft.league_id = l.league_id AND ft.team_name = demo.team_name
);

WITH sample_players AS (
    SELECT player_id, row_number() OVER (ORDER BY player_id)::integer AS sample_number
    FROM (
        SELECT player_id
        FROM public.player
        ORDER BY player_id
        LIMIT 11
    ) AS selected_players
),
sample_slots AS (
    SELECT *
    FROM (
        VALUES
            ('Demo Team Alpha', 1,  DATE '2024-10-22', NULL::date),
            ('Demo Team Alpha', 2,  DATE '2024-10-22', DATE '2025-01-15'),
            ('Demo Team Alpha', 4,  DATE '2024-10-22', NULL::date),
            ('Demo Team Alpha', 5,  DATE '2024-10-22', NULL::date),
            ('Demo Team Beta',  2,  DATE '2025-01-16', NULL::date),
            ('Demo Team Beta',  3,  DATE '2024-10-23', NULL::date),
            ('Demo Team Beta',  6,  DATE '2024-10-23', NULL::date),
            ('Demo Team Beta',  7,  DATE '2024-10-23', NULL::date),
            ('Demo Team Beta',  8,  DATE '2024-10-23', NULL::date),
            ('Demo Team Gamma', 9,  DATE '2024-10-23', NULL::date),
            ('Demo Team Gamma', 10, DATE '2024-10-23', NULL::date),
            ('Demo Team Gamma', 11, DATE '2024-10-24', NULL::date)
    ) AS slots (team_name, sample_number, date_added, date_dropped)
)
INSERT INTO public.roster_slot (team_id, player_id, date_added, date_dropped)
SELECT ft.team_id, p.player_id, slots.date_added, slots.date_dropped
FROM sample_slots AS slots
JOIN public.fantasy_team AS ft ON ft.team_name = slots.team_name
JOIN public.league AS l ON l.league_id = ft.league_id
    AND l.name = 'CS166 Demo League' AND l.season = 2024
JOIN sample_players AS p ON p.sample_number = slots.sample_number
WHERE NOT EXISTS (
    SELECT 1
    FROM public.roster_slot AS rs
    WHERE rs.team_id = ft.team_id
      AND rs.player_id = p.player_id
      AND rs.date_added = slots.date_added
);

WITH sample_players AS (
    SELECT player_id, row_number() OVER (ORDER BY player_id)::integer AS sample_number
    FROM (
        SELECT player_id
        FROM public.player
        ORDER BY player_id
        LIMIT 11
    ) AS selected_players
),
sample_transactions AS (
    SELECT *
    FROM (
        VALUES
            ('Demo Team Alpha', 1,  'add',  TIMESTAMP '2024-10-22 12:00:00'),
            ('Demo Team Alpha', 2,  'add',  TIMESTAMP '2024-10-22 12:05:00'),
            ('Demo Team Alpha', 4,  'add',  TIMESTAMP '2024-10-22 12:10:00'),
            ('Demo Team Alpha', 5,  'add',  TIMESTAMP '2024-10-22 12:15:00'),
            ('Demo Team Alpha', 2,  'drop', TIMESTAMP '2025-01-15 12:00:00'),
            ('Demo Team Beta',  2,  'add',  TIMESTAMP '2025-01-16 12:00:00'),
            ('Demo Team Beta',  3,  'add',  TIMESTAMP '2024-10-23 12:00:00'),
            ('Demo Team Beta',  6,  'add',  TIMESTAMP '2024-10-23 12:05:00'),
            ('Demo Team Beta',  7,  'add',  TIMESTAMP '2024-10-23 12:10:00'),
            ('Demo Team Beta',  8,  'add',  TIMESTAMP '2024-10-23 12:15:00'),
            ('Demo Team Gamma', 9,  'add',  TIMESTAMP '2024-10-23 12:00:00'),
            ('Demo Team Gamma', 10, 'add',  TIMESTAMP '2024-10-23 12:05:00'),
            ('Demo Team Gamma', 11, 'add',  TIMESTAMP '2024-10-24 12:00:00')
    ) AS transactions (team_name, sample_number, type, transaction_date)
)
INSERT INTO public.player_transaction (team_id, player_id, type, transaction_date)
SELECT ft.team_id, p.player_id, transactions.type, transactions.transaction_date
FROM sample_transactions AS transactions
JOIN public.fantasy_team AS ft ON ft.team_name = transactions.team_name
JOIN public.league AS l ON l.league_id = ft.league_id
    AND l.name = 'CS166 Demo League' AND l.season = 2024
JOIN sample_players AS p ON p.sample_number = transactions.sample_number
WHERE NOT EXISTS (
    SELECT 1
    FROM public.player_transaction AS pt
    WHERE pt.team_id = ft.team_id
      AND pt.player_id = p.player_id
      AND pt.type = transactions.type
      AND pt.transaction_date = transactions.transaction_date
);

COMMIT;
