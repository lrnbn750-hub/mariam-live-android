-- BAK LIVE gift economy: $5 support per 1,000 coins.
-- Host receives 50%; approved agency receives 12%; platform receives 38%.
-- Without an approved agency, platform receives the remaining 50%.
-- Additive and safe for existing wallet balances and gift history.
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
