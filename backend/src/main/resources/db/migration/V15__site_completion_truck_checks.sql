-- Only the owner side and the contractor add or remove dealers; family viewers, architects, engineers and
-- supervisors still see them. (Site completion at handover and truck photo checks need no schema change.)
UPDATE app_config SET config_value = REPLACE(config_value, ',MANAGE_SUPPLIERS', '')
WHERE config_key IN ('rbac.role.VIEWER', 'rbac.role.ARCHITECT', 'rbac.role.ENGINEER', 'rbac.role.SUPERVISOR');
