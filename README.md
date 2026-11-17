# CS166NBAProject

Fantasy NBA project using 2024-25 NBA data and synthetic fantasy-league data.

## Database schema

[`schema.sql`](./schema.sql) defines the project schema with PostgreSQL `snake_case`
table and column names.

The existing database is migrated in place by the Spring application using Flyway.
Those migrations preserve the imported NBA data and add the fantasy tables.