-- DESCRIPTION: Store signed license material so offline entitlement checks can re-verify uploaded license files.
-- ROLLBACK: alter table license_state drop column signed_license_key; restore system_release_metadata.schema_version to 39 before rerunning later migrations.

alter table license_state
    add column signed_license_key text null after claims_json;

update system_release_metadata
set schema_version = '40',
    updated_at = current_timestamp
where id = 1;
