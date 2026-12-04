-- DEPRECATED COMPATIBILITY ENTRY POINT.
-- Use gift-agency-revenue-migration.sql for the complete 50/12/38 agency split.
-- This file is retained for discoverability and is intentionally aligned with it.
BEGIN;

ALTER TABLE public.voice_room_gift_events
  ADD COLUMN IF NOT EXISTS agency_application_id BIGINT
    REFERENCES public.agency_applications(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS agency_share_usd_cents BIGINT NOT NULL DEFAULT 0
    CHECK (agency_share_usd_cents >= 0);

INSERT INTO public.wallet_settings(setting_key, setting_value, updated_at)
VALUES
  ('gift_earnings',
   '{"diamonds_per_gift_unit":1000,"usd_cents_per_gift_unit":500}'::jsonb,
   NOW())
ON CONFLICT (setting_key) DO UPDATE
SET setting_value = EXCLUDED.setting_value,
    updated_at = NOW();

COMMIT;
