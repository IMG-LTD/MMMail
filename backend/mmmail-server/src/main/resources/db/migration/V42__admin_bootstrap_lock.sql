-- DESCRIPTION: Add a serialized lock row for first self-hosted admin bootstrap.
-- ROLLBACK: drop table app_bootstrap_lock; restore system_release_metadata.schema_version to 41 before rerunning later migrations.
create table if not exists app_bootstrap_lock (
    lock_name varchar(64) not null primary key,
    created_at timestamp not null default current_timestamp
);

insert into app_bootstrap_lock (lock_name, created_at)
select 'first-admin', current_timestamp
where not exists (
    select 1 from app_bootstrap_lock where lock_name = 'first-admin'
);

update system_release_metadata
set schema_version = '42',
    updated_at = current_timestamp
where id = 1;
