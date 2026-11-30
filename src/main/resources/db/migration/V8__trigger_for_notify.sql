CREATE OR REPLACE FUNCTION notify_paper_events() RETURNS trigger AS $$
BEGIN
    PERFORM pg_notify('paper_events', tg_table_name);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS audit_job ON job;
DROP TRIGGER IF EXISTS audit_purgatory ON purgatory;
CREATE TRIGGER audit_job AFTER INSERT OR UPDATE OR DELETE ON job FOR EACH STATEMENT EXECUTE FUNCTION notify_paper_events();
CREATE TRIGGER audit_purgatory AFTER INSERT OR UPDATE OR DELETE ON purgatory FOR EACH STATEMENT EXECUTE FUNCTION notify_paper_events();