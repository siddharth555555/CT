-- Project details (roadmap F01). Columns the code makes decisions with go on project;
-- display-only details go in project_attribute as named key/value pairs.

ALTER TABLE project ADD COLUMN project_type VARCHAR(20) DEFAULT 'NEW_BUILD' NOT NULL;
ALTER TABLE project ADD COLUMN contract_type VARCHAR(20);
ALTER TABLE project ADD COLUMN budget NUMERIC(14, 2);
ALTER TABLE project ADD COLUMN status VARCHAR(20) DEFAULT 'PLANNING' NOT NULL;
ALTER TABLE project ADD COLUMN start_date DATE;
ALTER TABLE project ADD COLUMN target_end_date DATE;
ALTER TABLE project ADD CONSTRAINT ck_project_budget CHECK (budget IS NULL OR budget >= 0);
ALTER TABLE project ADD CONSTRAINT ck_project_dates
    CHECK (start_date IS NULL OR target_end_date IS NULL OR target_end_date >= start_date);

-- Display-only details of a project, e.g. CITY = Gurgaon, PLOT_SIZE = 200 gaj.
-- Allowed keys come from config key project.attributes, so a new field needs no migration.
-- A plain list owned by project (its tracking columns cover changes).
CREATE TABLE project_attribute (
    project_id BIGINT       NOT NULL,
    attr_key   VARCHAR(40)  NOT NULL,
    attr_value VARCHAR(500) NOT NULL,
    CONSTRAINT pk_project_attribute PRIMARY KEY (project_id, attr_key),
    CONSTRAINT fk_project_attribute_project FOREIGN KEY (project_id) REFERENCES project (id)
);

-- Only owners edit project details.
UPDATE app_config SET config_value = config_value || ',EDIT_PROJECT' WHERE config_key = 'rbac.role.OWNER';

INSERT INTO app_config (config_key, config_value, description, created_at, updated_at) VALUES
('project.attributes',
 'ADDRESS,CITY,PINCODE,PLOT_SIZE,BUILT_UP_AREA,FLOORS,SOCIETY_NAME,FLAT_NO,NOTES',
 'Display-only detail fields a project may have', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
