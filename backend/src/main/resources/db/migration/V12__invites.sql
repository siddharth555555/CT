-- Invites (roadmap F02): show who has joined and who is still only invited.

-- When the person first logged in. Null means they were added by phone (as a member or a supplier
-- contact) but haven't opened the app yet, so the owner sees them as "invited".
ALTER TABLE app_user ADD COLUMN first_login_at TIMESTAMP WITH TIME ZONE;

-- Users created by logging in have no creator; users created when someone added them do. Only the
-- first kind is known to have logged in. The rest get the date on their next login.
UPDATE app_user SET first_login_at = created_at WHERE created_by IS NULL;
