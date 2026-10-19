-- Run as the schema owner after access_control.sql, if using vpms_runtime.
-- The foundation health check reads only installation metadata.
-- Existing database v1 scripts are unchanged. Repeating this GRANT is safe.
GRANT SELECT ON vpms.schema_version TO 'vpms_runtime';
