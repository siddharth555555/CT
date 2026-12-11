-- Editable stage plan: not every job needs every standard stage, so the owner or site lead can add,
-- rename, re-gate, reorder and skip stages per site.
--
-- name: the stage's own name. Set for stages people add (their stage_code is CUSTOM_<n>) and when a
--       standard stage is renamed; null means "use the standard name for stage_code".
-- A removed stage gets status SKIPPED instead of being deleted, so its history, photos and any past
-- payment rounds stay valid, and a later floor or type change does not bring it back.
ALTER TABLE project_stage ADD COLUMN name VARCHAR(80);
