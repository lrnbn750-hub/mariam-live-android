-- One active screen-share lease per voice room.
-- The room_id primary key guarantees that concurrent requests cannot start
-- two screen shares in the same room.
CREATE TABLE IF NOT EXISTS voice_room_screen_shares (
  room_id UUID PRIMARY KEY REFERENCES voice_rooms(id) ON DELETE CASCADE,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS voice_room_screen_shares_last_seen_idx
  ON voice_room_screen_shares(last_seen_at);
