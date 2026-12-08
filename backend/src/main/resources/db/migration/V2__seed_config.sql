-- Runtime config. List values are comma-separated.
-- Values are read on every use, so edits apply immediately (no restart).

INSERT INTO app_config (config_key, config_value, description, created_at, updated_at) VALUES
('auth.dummy-otp',       '123456',              'Fixed OTP accepted at login until a real OTP provider is added', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('auth.token-ttl-days',  '7',                   'Days a login token stays valid',                                CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('auth.public-paths',    '/health,/auth/login', 'Paths reachable without a token',                               CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),

('rbac.role.OWNER',      'VIEW_PROJECT,MANAGE_MEMBERS,APPROVE_MILESTONE,VIEW_PAYMENTS', 'Project owner: full control',          CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('rbac.role.VIEWER',     'VIEW_PROJECT',                                                'Family member: read only',             CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('rbac.role.CONTRACTOR', 'VIEW_PROJECT,LOG_WORK,REQUEST_MILESTONE',                     'Logs work, requests milestone payments', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('rbac.role.DEALER',     'VIEW_PROJECT,RECORD_DELIVERY',                                'Records deliveries and bills',         CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('rbac.role.ARCHITECT',  'VIEW_PROJECT,UPLOAD_DRAWINGS',                                'Uploads drawings',                     CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('rbac.role.ENGINEER',   'VIEW_PROJECT,SIGN_OFF',                                       'Structural sign-off',                  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('rbac.role.SUPERVISOR', 'VIEW_PROJECT,CONFIRM_DELIVERY',                               'Confirms deliveries on site',          CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
