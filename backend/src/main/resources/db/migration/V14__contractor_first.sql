-- Contractor-first sites: a contractor can set up a site, log trucks as they arrive, and keep his own
-- material money on jobs where he supplies the material.

-- The member who set up the site without being its owner (a contractor). On top of their role they
-- get the permissions in config key rbac.lead (add people, edit the site), so a site can run before
-- the owner joins.
ALTER TABLE project_member ADD COLUMN site_lead BOOLEAN DEFAULT FALSE NOT NULL;

-- Whose money pays for an order's material: OWNER (labour-only jobs, or anything the owner orders
-- himself) or CONTRACTOR (orders from the contractor's side on labour + material and turnkey jobs).
-- Only that side sees the order's rates, bill amounts, bill files and payments, and records payments.
ALTER TABLE purchase_order ADD COLUMN bought_by VARCHAR(20) DEFAULT 'OWNER' NOT NULL;
ALTER TABLE purchase_order ADD CONSTRAINT ck_purchase_order_bought_by CHECK (bought_by IN ('OWNER', 'CONTRACTOR'));

-- Orders already placed by a contractor on a job where he supplies the material are his.
UPDATE purchase_order SET bought_by = 'CONTRACTOR'
WHERE project_id IN (SELECT id FROM project WHERE contract_type IN ('LABOUR_MATERIAL', 'TURNKEY'))
  AND created_by IN (SELECT m.user_id FROM project_member m
                     WHERE m.project_id = purchase_order.project_id AND m.role = 'CONTRACTOR');

INSERT INTO app_config (config_key, config_value, description, created_at, updated_at) VALUES
('rbac.lead', 'MANAGE_MEMBERS,EDIT_PROJECT',
 'Extra permissions for the member who set up a site without being its owner', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- Contractors record payments to their own dealers and payments they receive on their payment terms.
UPDATE app_config SET config_value = config_value || ',RECORD_PAYMENT' WHERE config_key = 'rbac.role.CONTRACTOR';
