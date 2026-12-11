-- Stage plan templates people save for themselves (no new table: stage_template holds them too).
--
-- stage_template rows with owner_user_id NULL are the standard plans per project type (V7), as before.
-- Rows with an owner are that person's saved template, named template_name (unique per owner), saved
-- from one of their sites: name = the stage's own name for added or renamed stages, skipped = the stage
-- was removed on that site (a new site gets it as SKIPPED, so it can be brought back).
ALTER TABLE stage_template ADD COLUMN owner_user_id BIGINT;
ALTER TABLE stage_template ADD COLUMN template_name VARCHAR(80);
ALTER TABLE stage_template ADD COLUMN name VARCHAR(80);
ALTER TABLE stage_template ADD COLUMN skipped BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE stage_template ADD CONSTRAINT fk_stage_template_owner FOREIGN KEY (owner_user_id) REFERENCES app_user (id);
-- Owner and template name are both set or both empty.
ALTER TABLE stage_template ADD CONSTRAINT ck_stage_template_owner
    CHECK ((owner_user_id IS NULL) = (template_name IS NULL));
-- One row per stage code in a plan. For the standard plans (owner NULL) the old (project_type, stage_code)
-- rule is still kept by the seed migrations only, since NULLs never clash in a unique key.
ALTER TABLE stage_template DROP CONSTRAINT uq_stage_template;
ALTER TABLE stage_template ADD CONSTRAINT uq_stage_template UNIQUE (owner_user_id, template_name, project_type, stage_code);
CREATE INDEX ix_stage_template_owner ON stage_template (owner_user_id);

-- Which plan a site was set up from, in words ("Standard", a template's name, "Copy of Sharma house",
-- "Empty"). Shown on the site; the plan itself lives in project_stage.
ALTER TABLE project ADD COLUMN plan_name VARCHAR(120);
