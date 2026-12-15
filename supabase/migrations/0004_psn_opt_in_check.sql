-- SPEC §3 (amended): PSN sync is opt-in and requires a recorded risk acknowledgement.
-- Enforced in the database, not only in the UI.
alter table public.user_settings
  drop constraint if exists user_settings_psn_ack_chk;
alter table public.user_settings
  add constraint user_settings_psn_ack_chk
  check (not psn_sync_enabled or psn_risk_acknowledged_at is not null);
