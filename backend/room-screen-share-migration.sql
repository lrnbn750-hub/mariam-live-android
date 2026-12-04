-- One active screen-share lease per voice room.
-- The room_id primary key guarantees one active share even under concurrent starts.
CREATE TABLE IF NOT EXISTS public.voice_room_screen_shares (
  room_id UUID PRIMARY KEY REFERENCES public.voice_rooms(id) ON DELETE CASCADE,
  user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS voice_room_screen_shares_last_seen_idx
  ON public.voice_room_screen_shares(last_seen_at);

GRANT SELECT, INSERT, UPDATE, DELETE
  ON public.voice_room_screen_shares TO :"app_role";
