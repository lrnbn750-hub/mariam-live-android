-- BAK LIVE: move the six active SVGA gift assets to VPS storage.
-- This migration changes only animation URLs; balances, prices and gift history are untouched.
UPDATE room_gifts
SET animation_url = 'https://nokiraq.duckdns.org/gift-assets/' || gift_id || '.svga?v=20261204'
WHERE gift_id IN (
  'boss_lighter_entry',
  'gift_106',
  'golden_mandala_goddess_entry',
  'ice_wolf_entry',
  'proud_lion_cliff_entry',
  'red_romance_entry'
);
