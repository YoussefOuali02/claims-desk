-- Gives the policy service its own database login and schema. Safe to run on every start.
-- It is given nothing in the claims schema, so it cannot read or change a claim.
select 'create role policies login' where not exists (select from pg_roles where rolname = 'policies') \gexec
alter role policies password :'password';
create schema if not exists policies authorization policies;
