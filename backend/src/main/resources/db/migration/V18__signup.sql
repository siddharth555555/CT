-- Sign up is its own public endpoint, separate from login (login no longer creates accounts).
UPDATE app_config SET config_value = config_value || ',/auth/signup', updated_at = CURRENT_TIMESTAMP
 WHERE config_key = 'auth.public-paths';
