-- BAK LIVE room progression. Room XP is independent from account XP.
ALTER TABLE public.voice_rooms
  ADD COLUMN IF NOT EXISTS room_level_xp bigint NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS room_level_last_tick_at timestamptz NOT NULL DEFAULT NOW();

CREATE INDEX IF NOT EXISTS voice_rooms_room_level_xp_idx
  ON public.voice_rooms(room_level_xp);
