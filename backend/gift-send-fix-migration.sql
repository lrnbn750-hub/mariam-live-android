-- BAK LIVE: restore the approved gift-send economy.
-- Safe/idempotent: does not alter wallet balances, past transactions, or gift history.
BEGIN;

INSERT INTO public.wallet_settings(setting_key, setting_value, updated_at)
VALUES
  ('gift_earnings',
   '{"diamonds_per_gift_unit":1000,"usd_cents_per_gift_unit":250}'::jsonb,
   NOW()),
  ('platform_share',
   '{"creator_percent":50,"platform_percent":50}'::jsonb,
   NOW())
ON CONFLICT (setting_key) DO UPDATE
SET setting_value = EXCLUDED.setting_value,
    updated_at = NOW();

-- Approved conversion: 500 spendable coins = 1 gift unit.
-- Each of the six current SVGA gifts costs 1,000 coins, therefore 2 units.
UPDATE public.room_gifts
SET gift_units = price_coins / 500
WHERE gift_id IN (
  'boss_lighter_entry',
  'gift_106',
  'golden_mandala_goddess_entry',
  'ice_wolf_entry',
  'proud_lion_cliff_entry',
  'red_romance_entry'
)
AND price_coins > 0
AND price_coins % 500 = 0;

COMMIT;
