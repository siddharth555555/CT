-- Document vault (V16): each site keeps its drawings, approvals, agreements, reports, bills and warranties in
-- one searchable place. No new table: a vault document is an attachment with purpose DOCUMENT that sits
-- on the project itself rather than on one order, stage, milestone or day.
--   title, category, notes  what it is, for search (category from config document.categories)
--   visibility              EVERYONE on the site, or ONLY_ME (the uploader alone, e.g. the contractor's
--                           own dealer bills on a job where the material is his)
--   revision, replaces_id   a new version of a drawing points at the one it replaces (revision + 1)
--   replaced_at             set on the old version when a newer one arrives, so lists show only the
--                           latest; cleared again if the newer version is removed
ALTER TABLE attachment ADD COLUMN title VARCHAR(200);
ALTER TABLE attachment ADD COLUMN category VARCHAR(30);
ALTER TABLE attachment ADD COLUMN notes VARCHAR(500);
ALTER TABLE attachment ADD COLUMN visibility VARCHAR(10);
ALTER TABLE attachment ADD COLUMN revision INT;
ALTER TABLE attachment ADD COLUMN replaces_id BIGINT;
ALTER TABLE attachment ADD COLUMN replaced_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE attachment ADD CONSTRAINT fk_attachment_replaces FOREIGN KEY (replaces_id) REFERENCES attachment (id);
CREATE INDEX ix_attachment_project_purpose ON attachment (project_id, purpose);
CREATE INDEX ix_attachment_replaces ON attachment (replaces_id);

ALTER TABLE attachment DROP CONSTRAINT ck_attachment_target;
ALTER TABLE attachment ADD CONSTRAINT ck_attachment_target CHECK (
    (purpose = 'DELIVERY' AND delivery_id IS NOT NULL
        AND order_line_id IS NULL AND stage_id IS NULL AND milestone_id IS NULL AND daily_log_id IS NULL)
    OR (purpose = 'BILL' AND order_line_id IS NOT NULL
        AND delivery_id IS NULL AND stage_id IS NULL AND milestone_id IS NULL AND daily_log_id IS NULL)
    OR (purpose = 'SIGN_OFF' AND stage_id IS NOT NULL
        AND delivery_id IS NULL AND order_line_id IS NULL AND milestone_id IS NULL AND daily_log_id IS NULL)
    OR (purpose = 'PAYMENT_REQUEST' AND milestone_id IS NOT NULL
        AND delivery_id IS NULL AND order_line_id IS NULL AND stage_id IS NULL AND daily_log_id IS NULL)
    OR (purpose = 'DAILY_LOG' AND daily_log_id IS NOT NULL
        AND delivery_id IS NULL AND order_line_id IS NULL AND stage_id IS NULL AND milestone_id IS NULL)
    OR (purpose = 'DOCUMENT'
        AND delivery_id IS NULL AND order_line_id IS NULL AND stage_id IS NULL AND milestone_id IS NULL
        AND daily_log_id IS NULL));
-- Vault fields are set on documents and only on documents.
ALTER TABLE attachment ADD CONSTRAINT ck_attachment_document CHECK (
    (purpose = 'DOCUMENT' AND title IS NOT NULL AND category IS NOT NULL AND visibility IN ('EVERYONE', 'ONLY_ME')
        AND revision >= 1)
    OR (purpose <> 'DOCUMENT' AND title IS NULL AND category IS NULL AND notes IS NULL AND visibility IS NULL
        AND revision IS NULL AND replaces_id IS NULL AND replaced_at IS NULL));

INSERT INTO app_config (config_key, config_value, description, created_at, updated_at) VALUES
('document.categories', 'DRAWING,STRUCTURAL,APPROVAL,AGREEMENT,REPORT,BILL,WARRANTY,PHOTO,OTHER',
 'Kinds of document a site''s vault files under', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('document.max-mb', '25',
 'Largest vault document, in MB (drawing PDFs are bigger than proof photos)', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- UPLOAD_DRAWINGS was never used by code; it becomes the vault's upload permission, and the people who
-- produce site paperwork get it too. Supervisors and viewers can read the vault but not add to it.
UPDATE app_config SET config_value = REPLACE(config_value, 'UPLOAD_DRAWINGS', 'UPLOAD_DOCUMENTS')
WHERE config_key LIKE 'rbac.%';
UPDATE app_config SET config_value = config_value || ',UPLOAD_DOCUMENTS'
WHERE config_key IN ('rbac.role.OWNER', 'rbac.role.CONTRACTOR', 'rbac.role.ENGINEER');
