# CS166NBAProject

Fantasy NBA project using 2024-25 NBA data and synthetic fantasy-league data.

## Database schema

[`schema.sql`](./schema.sql) is a reference copy of the project schema, using PostgreSQL `snake_case` table and column names. 
- The NBA tables were from the balldontlie.io API. The fantasy tables were added on top of them.

## Data sources

- NBA data: 2024-25 season, retrieved from the balldontlie.io API.
- Fantasy data (users, leagues, teams, roster slots, transactions): synthetic.

## Fantasy sample data

[`fantasy_sample_data.sql`](./fantasy_sample_data.sql) inserts a small, synthetic fantasy league for demonstration. Run it after creating the schema and loading NBA player data;
it requires at least eleven players and is safe to rerun.

## Connect to the database

The database is PostgreSQL, hosted on Neon.

1. Install the PostgreSQL client so `psql` is available.
2. Replace the host, database name, and role in this command, then enter the password when prompted.

```bash
psql "postgresql://<role>@<direct-host>/<dbname>?sslmode=require" -W
```

## Load the supplied sample data

`nba_sample_data.sql` contains NBA records originally retrieved from the
BALLDONTLIE API (https://balldontlie.io), exported from the project database.
No API key or API access is needed to load these records. The fantasy data is synthetic.

To build the database from scratch, run these in order on an empty PostgreSQL database:
```bash
psql "<connection string>" -f schema.sql
psql "<connection string>" -f nba_sample_data.sql
psql "<connection string>" -f fantasy_sample_data.sql
```


## Run the application

The application uses a Java text interface and JDBC to connect to PostgreSQL.

1. Install JDK 17 or later and Maven.
2. Copy `.env.example` to `.env` if it does not already exist, then fill in your database connection details.
3. From the project directory, run:

```bash
mvn compile exec:java
```
Note: if having troubles trying to compile, try:
```bash
mvn clean compile exec:java
```

`pom.xml` contains the build settings and PostgreSQL JDBC dependency.

## Queries and indexing analysis

- `queries.sql`: the 7 report queries (also in app's Reports menu). Run with `psql "<connection string>" -v season=2024 -v league_id=<id> -f queries.sql`
- `indexing_analysis.sql`: compares two queries with and without their indexes using `EXPLAIN ANALYZE`. Run as the table owner, since it drops and recreates indexes.
