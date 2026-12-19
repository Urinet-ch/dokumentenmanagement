do $$ begin
    if not exists (select from pg_roles where rolname = 'archiv_owner') then
        create role archiv_owner login password 'attrappe-owner';
    end if;
    if not exists (select from pg_roles where rolname = 'archiv_app') then
        create role archiv_app login password 'synthetic-app-database-password-not-a-secret';
    end if;
end $$;
alter role archiv_owner with login password 'attrappe-owner';
alter role archiv_app with login password 'synthetic-app-database-password-not-a-secret';
grant create on database quarkus to archiv_owner;
alter schema public owner to archiv_owner;
create extension if not exists vector with schema public;
