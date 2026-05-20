-- DESCRIPTION: Backfill quickstart organization access for seeded local accounts.
-- ROLLBACK: delete org_member rows 9200000005101/9200000005102 and org_workspace row 9200000005001 if no local quickstart data should remain; restore system_release_metadata.schema_version to 40 before rerunning later migrations.

insert ignore into org_workspace (id, owner_id, name, slug, created_at, updated_at, deleted)
select 9200000005001, 1, 'MMMail Quickstart Workspace', 'mmmail-quickstart', current_timestamp, current_timestamp, 0
where exists (
  select 1 from user_account
  where id = 1 and email = 'admin@mmmail.local' and deleted = 0
);

insert ignore into org_member (id, org_id, user_id, user_email, role, status, invited_by, joined_at, created_at, updated_at, deleted)
select 9200000005101, 9200000005001, 1, 'admin@mmmail.local', 'OWNER', 'ACTIVE', 1, current_timestamp, current_timestamp, current_timestamp, 0
where exists (
  select 1 from user_account
  where id = 1 and email = 'admin@mmmail.local' and deleted = 0
);

insert ignore into org_member (id, org_id, user_id, user_email, role, status, invited_by, joined_at, created_at, updated_at, deleted)
select 9200000005102, 9200000005001, 2, 'demo@mmmail.local', 'MEMBER', 'ACTIVE', 1, current_timestamp, current_timestamp, current_timestamp, 0
where exists (
  select 1 from user_account
  where id = 2 and email = 'demo@mmmail.local' and deleted = 0
);

update system_release_metadata
set schema_version = '41',
    updated_at = current_timestamp
where id = 1;
