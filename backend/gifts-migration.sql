-- BAK LIVE gifts: additive migration; does not alter existing balances or settings.
CREATE TABLE IF NOT EXISTS room_gifts (
  gift_id varchar(64) PRIMARY KEY,
  name varchar(100) NOT NULL,
  animation_url text NOT NULL,
  price_coins bigint NOT NULL CHECK (price_coins > 0),
  gift_units integer NOT NULL DEFAULT 1 CHECK (gift_units > 0),
  active boolean NOT NULL DEFAULT true,
  sort_order integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS voice_room_gift_events (
  id bigserial PRIMARY KEY,
  room_id uuid NOT NULL REFERENCES voice_rooms(id) ON DELETE CASCADE,
  sender_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  recipient_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  gift_id varchar(64) NOT NULL REFERENCES room_gifts(gift_id),
  quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 99),
  total_coins bigint NOT NULL CHECK (total_coins > 0),
  diamonds_awarded bigint NOT NULL CHECK (diamonds_awarded > 0),
  creator_earnings_usd_cents bigint NOT NULL CHECK (creator_earnings_usd_cents >= 0),
  platform_share_usd_cents bigint NOT NULL DEFAULT 0 CHECK (platform_share_usd_cents >= 0),
  event_key varchar(180) NOT NULL UNIQUE,
  created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE voice_room_gift_events
  ADD COLUMN IF NOT EXISTS platform_share_usd_cents bigint NOT NULL DEFAULT 0
  CHECK (platform_share_usd_cents >= 0);

CREATE INDEX IF NOT EXISTS voice_room_gift_events_room_id_id_idx
  ON voice_room_gift_events(room_id, id);

-- Starter catalog entries are placeholders until licensed animation assets are uploaded.
INSERT INTO room_gifts(gift_id,name,animation_url,price_coins,gift_units,sort_order)
VALUES
 ('rose','وردة','',500,1,10),
 ('car','سيارة','',2000,4,20),
 ('lion','أسد','',10000,20,30),
 ('plane','طائرة','',20000,40,40),
 ('castle','قصر','',50000,100,50)
ON CONFLICT (gift_id) DO NOTHING;


-- Aladdin animated gift. The animation is served from this repository's raw asset URL.
-- Re-running the migration updates the catalog row without changing wallet balances.
INSERT INTO room_gifts(gift_id,name,animation_url,price_coins,gift_units,active,sort_order)
VALUES (
  'aladdin',
  '🧞‍♂️ علاء الدين',
  'https://raw.githubusercontent.com/lrnbn750-hub/mariam-live-android/feature/bak-live-svga-gifts-from-working-43581935436/app/src/main/res/raw/aladdin.svga',
  1000,
  1,
  TRUE,
  25
)
ON CONFLICT (gift_id) DO UPDATE SET
  name=EXCLUDED.name,
  animation_url=EXCLUDED.animation_url,
  price_coins=EXCLUDED.price_coins,
  gift_units=EXCLUDED.gift_units,
  active=EXCLUDED.active,
  sort_order=EXCLUDED.sort_order;


-- BAK LIVE room gift catalog refresh.
-- Remove the four unwanted starter gifts while preserving existing wallet data.
UPDATE room_gifts
SET active=FALSE
WHERE gift_id IN ('car','lion','plane','castle');

UPDATE room_gifts SET price_coins=5, active=TRUE, sort_order=10 WHERE gift_id='rose';

-- Keep Rose and Aladdin, and add the seven requested catalog gifts.
INSERT INTO room_gifts(gift_id,name,animation_url,price_coins,gift_units,active,sort_order)
VALUES
 ('lollipop','مصاصة','',10,1,TRUE,20),
 ('donut','دونات','',15,1,TRUE,30),
 ('magic_star','نجمة سحرية','',20,1,TRUE,40),
 ('pink_kiss','قبلة وردية','',30,1,TRUE,50),
 ('royal_bell','جرس ذهبي','',40,1,TRUE,60),
 ('ruby_ring','خاتم ياقوت','',60,1,TRUE,70),
 ('royal_crown','تاج ملكي','',100,1,TRUE,80)
ON CONFLICT (gift_id) DO UPDATE SET
 name=EXCLUDED.name,
 price_coins=EXCLUDED.price_coins,
 gift_units=EXCLUDED.gift_units,
 active=TRUE,
 sort_order=EXCLUDED.sort_order;


-- Final visual catalog: butterfly, rose bouquet, donut, magic star,
-- pink kiss, magic lantern, ruby ring and royal crown.
-- Old placeholder gifts are deactivated; wallet balances are untouched.
UPDATE room_gifts
SET active=FALSE
WHERE gift_id IN ('car','lion','plane','castle','aladdin','lollipop','royal_bell');

INSERT INTO room_gifts(gift_id,name,animation_url,price_coins,gift_units,active,sort_order)
VALUES
 ('butterfly','فراشة كريستال','',5,1,TRUE,10),
 ('magic_lantern','فانوس سحري','',40,1,TRUE,60)
ON CONFLICT (gift_id) DO UPDATE SET
 name=EXCLUDED.name,
 price_coins=EXCLUDED.price_coins,
 active=TRUE,
 sort_order=EXCLUDED.sort_order;

UPDATE room_gifts SET name='باقة ورد',price_coins=10,active=TRUE,sort_order=20 WHERE gift_id='rose';
UPDATE room_gifts SET name='دونات',price_coins=15,active=TRUE,sort_order=30 WHERE gift_id='donut';
UPDATE room_gifts SET name='نجمة سحرية',price_coins=20,active=TRUE,sort_order=40 WHERE gift_id='magic_star';
UPDATE room_gifts SET name='قبلة حب',price_coins=30,active=TRUE,sort_order=50 WHERE gift_id='pink_kiss';
UPDATE room_gifts SET name='خاتم ياقوت',price_coins=60,active=TRUE,sort_order=70 WHERE gift_id='ruby_ring';
UPDATE room_gifts SET name='تاج ملكي',price_coins=100,active=TRUE,sort_order=80 WHERE gift_id='royal_crown';


-- BAK LIVE: replace the previous catalog with the six supplied SVGA gifts.
-- Keep historical gift events and wallet balances unchanged.
UPDATE room_gifts
SET active=FALSE
WHERE gift_id NOT IN (
  'boss_lighter_entry',
  'gift_106',
  'golden_mandala_goddess_entry',
  'ice_wolf_entry',
  'proud_lion_cliff_entry',
  'red_romance_entry'
);

INSERT INTO room_gifts
  (gift_id,name,animation_url,price_coins,gift_units,active,sort_order)
VALUES
  ('boss_lighter_entry','ولاعة الزعيم',
   'https://raw.githubusercontent.com/lrnbn750-hub/mariam-live-android/feature/bak-live-family-android-2026-12-02/app/src/main/assets/gifts/boss_lighter_entry.svga',
   1000,1,TRUE,10),
  ('gift_106','هدية 106',
   'https://raw.githubusercontent.com/lrnbn750-hub/mariam-live-android/feature/bak-live-family-android-2026-12-02/app/src/main/assets/gifts/gift_106.svga',
   1000,1,TRUE,20),
  ('golden_mandala_goddess_entry','الإلهة الذهبية',
   'https://raw.githubusercontent.com/lrnbn750-hub/mariam-live-android/feature/bak-live-family-android-2026-12-02/app/src/main/assets/gifts/golden_mandala_goddess_entry.svga',
   1000,1,TRUE,30),
  ('ice_wolf_entry','ذئب الجليد',
   'https://raw.githubusercontent.com/lrnbn750-hub/mariam-live-android/feature/bak-live-family-android-2026-12-02/app/src/main/assets/gifts/ice_wolf_entry.svga',
   1000,1,TRUE,40),
  ('proud_lion_cliff_entry','الأسد الفخم',
   'https://raw.githubusercontent.com/lrnbn750-hub/mariam-live-android/feature/bak-live-family-android-2026-12-02/app/src/main/assets/gifts/proud_lion_cliff_entry.svga',
   1000,1,TRUE,50),
  ('red_romance_entry','الرومانسية الحمراء',
   'https://raw.githubusercontent.com/lrnbn750-hub/mariam-live-android/feature/bak-live-family-android-2026-12-02/app/src/main/assets/gifts/red_romance_entry.svga',
   1000,1,TRUE,60)
ON CONFLICT (gift_id) DO UPDATE SET
  name=EXCLUDED.name,
  animation_url=EXCLUDED.animation_url,
  price_coins=EXCLUDED.price_coins,
  gift_units=EXCLUDED.gift_units,
  active=TRUE,
  sort_order=EXCLUDED.sort_order;
