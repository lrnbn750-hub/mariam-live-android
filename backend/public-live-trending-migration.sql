BEGIN;

-- Public camera-live trend: same daily scoring policy as voice rooms.
CREATE TABLE IF NOT EXISTS public.public_live_daily_trends (
  stream_id uuid NOT NULL REFERENCES public.live_streams(id) ON DELETE CASCADE,
  trend_date date NOT NULL,
  points bigint NOT NULL DEFAULT 0 CHECK (points >= 0),
  comment_count bigint NOT NULL DEFAULT 0 CHECK (comment_count >= 0),
  host_seconds bigint NOT NULL DEFAULT 0 CHECK (host_seconds >= 0),
  updated_at timestamptz NOT NULL DEFAULT NOW(),
  PRIMARY KEY (stream_id, trend_date)
);

CREATE INDEX IF NOT EXISTS public_live_daily_trends_rank_idx
  ON public.public_live_daily_trends(trend_date, points DESC);

CREATE TABLE IF NOT EXISTS public.public_live_trend_message_minutes (
  stream_id uuid NOT NULL REFERENCES public.live_streams(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  minute_bucket bigint NOT NULL,
  message_count smallint NOT NULL DEFAULT 0 CHECK (message_count BETWEEN 0 AND 10),
  created_at timestamptz NOT NULL DEFAULT NOW(),
  PRIMARY KEY (stream_id, user_id, minute_bucket)
);

CREATE TABLE IF NOT EXISTS public.public_live_trend_host_sessions (
  stream_id uuid NOT NULL REFERENCES public.live_streams(id) ON DELETE CASCADE,
  trend_date date NOT NULL,
  last_seen_at timestamptz NOT NULL DEFAULT NOW(),
  PRIMARY KEY (stream_id, trend_date)
);

COMMIT;
