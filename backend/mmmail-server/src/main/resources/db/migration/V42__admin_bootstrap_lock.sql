-- DESCRIPTION: Add a serialized lock row for first self-hosted admin bootstrap.
-- ROLLBACK: drop table app_bootstrap_lock;
create table if not exists app_bootstrap_lock (
    lock_name varchar(64) not null primary key,
    created_at timestamp not null default current_timestamp
);

insert into app_bootstrap_lock (lock_name, created_at)
select 'first-admin', current_timestamp
where not exists (
    select 1 from app_bootstrap_lock where lock_name = 'first-admin'
);
