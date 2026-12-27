-- Gives the AI service its own database login and schema. Safe to run on every start.
-- It is given nothing in the claims schema, so it cannot read or change a claim.
select 'create role ai login' where not exists (select from pg_roles where rolname = 'ai') \gexec
alter role ai password :'password';
create schema if not exists ai authorization ai;
