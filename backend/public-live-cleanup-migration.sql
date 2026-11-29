BEGIN;

ALTER TABLE live_streams
  ADD COLUMN IF NOT EXISTS last_heartbeat_at timestamptz NOT NULL DEFAULT NOW(),
  ADD COLUMN IF NOT EXISTS end_reason text;

CREATE INDEX IF NOT EXISTS live_streams_stale_heartbeat_idx
  ON live_streams(last_heartbeat_at)
  WHERE status='live';

COMMIT;
