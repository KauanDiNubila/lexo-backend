alter table users add column totp_last_step bigint;

update users set totp_pending_secret = null where totp_enabled and totp_secret is not null;
