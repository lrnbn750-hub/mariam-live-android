BEGIN;

CREATE TABLE IF NOT EXISTS live_streams (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  host_user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  livekit_room_name varchar(100) NOT NULL UNIQUE,
  title varchar(120) NOT NULL DEFAULT '',
  category varchar(24) NOT NULL DEFAULT 'chat' CHECK (category IN ('chat','dating','games','interests','emotional')),
  is_announcement boolean NOT NULL DEFAULT false,
  status varchar(16) NOT NULL DEFAULT 'live'
    CHECK (status IN ('live','ended')),
  viewer_count integer NOT NULL DEFAULT 0 CHECK (viewer_count >= 0),
  likes_count bigint NOT NULL DEFAULT 0 CHECK (likes_count >= 0),
  started_at timestamptz NOT NULL DEFAULT NOW(),
  ended_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT NOW(),
  updated_at timestamptz NOT NULL DEFAULT NOW(),
  CHECK ((status = 'live' AND ended_at IS NULL) OR (status = 'ended' AND ended_at IS NOT NULL))
);

CREATE UNIQUE INDEX IF NOT EXISTS live_streams_one_live_per_host
  ON live_streams(host_user_id) WHERE status = 'live';
CREATE INDEX IF NOT EXISTS live_streams_live_started_idx
  ON live_streams(started_at DESC) WHERE status = 'live';

CREATE TABLE IF NOT EXISTS live_stream_viewers (
  stream_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  joined_at timestamptz NOT NULL DEFAULT NOW(),
  last_seen_at timestamptz NOT NULL DEFAULT NOW(),
  PRIMARY KEY (stream_id, user_id)
);
CREATE INDEX IF NOT EXISTS live_stream_viewers_last_seen_idx
  ON live_stream_viewers(stream_id, last_seen_at DESC);

CREATE TABLE IF NOT EXISTS live_stream_messages (
  id bigserial PRIMARY KEY,
  stream_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  message varchar(500) NOT NULL CHECK (length(btrim(message)) BETWEEN 1 AND 500),
  created_at timestamptz NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS live_stream_messages_feed_idx
  ON live_stream_messages(stream_id, id DESC);

CREATE TABLE IF NOT EXISTS live_stream_likes (
  stream_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT NOW(),
  PRIMARY KEY (stream_id, user_id)
);

CREATE TABLE IF NOT EXISTS live_stream_user_moderation (
  id bigserial PRIMARY KEY,
  stream_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  action varchar(12) NOT NULL CHECK (action IN ('mute','ban')),
  expires_at timestamptz,
  created_by uuid NOT NULL REFERENCES users(id),
  created_at timestamptz NOT NULL DEFAULT NOW(),
  revoked_at timestamptz,
  UNIQUE (stream_id, user_id, action, created_at)
);
CREATE INDEX IF NOT EXISTS live_stream_moderation_active_idx
  ON live_stream_user_moderation(stream_id, user_id, action)
  WHERE revoked_at IS NULL;

CREATE TABLE IF NOT EXISTS live_stream_reports (
  id bigserial PRIMARY KEY,
  stream_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE CASCADE,
  reporter_user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  reported_user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  reason varchar(40) NOT NULL,
  details varchar(1000) NOT NULL DEFAULT '',
  status varchar(16) NOT NULL DEFAULT 'pending'
    CHECK (status IN ('pending','reviewed','dismissed','actioned')),
  created_at timestamptz NOT NULL DEFAULT NOW(),
  reviewed_at timestamptz,
  reviewed_by uuid REFERENCES users(id),
  CHECK (reporter_user_id <> reported_user_id)
);
CREATE INDEX IF NOT EXISTS live_stream_reports_status_idx
  ON live_stream_reports(status, created_at DESC);

CREATE TABLE IF NOT EXISTS live_stream_gift_events (
  id bigserial PRIMARY KEY,
  stream_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE RESTRICT,
  sender_id uuid NOT NULL REFERENCES users(id),
  recipient_id uuid NOT NULL REFERENCES users(id),
  gift_id varchar(64) NOT NULL REFERENCES room_gifts(gift_id),
  quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 99),
  total_coins bigint NOT NULL CHECK (total_coins > 0),
  diamonds_awarded bigint NOT NULL CHECK (diamonds_awarded >= 0),
  creator_earnings_usd_cents bigint NOT NULL CHECK (creator_earnings_usd_cents >= 0),
  agency_id bigint REFERENCES agency_applications(id),
  agency_earnings_usd_cents bigint NOT NULL DEFAULT 0 CHECK (agency_earnings_usd_cents >= 0),
  platform_share_usd_cents bigint NOT NULL CHECK (platform_share_usd_cents >= 0),
  event_key varchar(180) NOT NULL UNIQUE,
  created_at timestamptz NOT NULL DEFAULT NOW(),
  CHECK (sender_id <> recipient_id)
);
CREATE INDEX IF NOT EXISTS live_stream_gift_events_feed_idx
  ON live_stream_gift_events(stream_id, id DESC);

CREATE TABLE IF NOT EXISTS live_stream_agency_earnings (
  id bigserial PRIMARY KEY,
  agency_id bigint NOT NULL REFERENCES agency_applications(id),
  member_user_id uuid NOT NULL REFERENCES users(id),
  gift_event_id bigint NOT NULL UNIQUE REFERENCES live_stream_gift_events(id) ON DELETE RESTRICT,
  event_key varchar(180) NOT NULL UNIQUE,
  amount_usd_cents bigint NOT NULL CHECK (amount_usd_cents >= 0),
  status varchar(20) NOT NULL DEFAULT 'available'
    CHECK (status IN ('available','pending','paid','reversed')),
  reserved_usd_cents bigint NOT NULL DEFAULT 0 CHECK (reserved_usd_cents >= 0),
  paid_usd_cents bigint NOT NULL DEFAULT 0 CHECK (paid_usd_cents >= 0),
  created_at timestamptz NOT NULL DEFAULT NOW(),
  CHECK (reserved_usd_cents + paid_usd_cents <= amount_usd_cents)
);

CREATE TABLE IF NOT EXISTS live_pk_matches (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  stream_a_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE RESTRICT,
  stream_b_id uuid NOT NULL REFERENCES live_streams(id) ON DELETE RESTRICT,
  host_a_id uuid NOT NULL REFERENCES users(id),
  host_b_id uuid NOT NULL REFERENCES users(id),
  invited_by uuid NOT NULL REFERENCES users(id),
  status varchar(16) NOT NULL DEFAULT 'pending'
    CHECK (status IN ('pending','countdown','active','completed','rejected','cancelled','expired')),
  score_a bigint NOT NULL DEFAULT 0 CHECK (score_a >= 0),
  score_b bigint NOT NULL DEFAULT 0 CHECK (score_b >= 0),
  invited_at timestamptz NOT NULL DEFAULT NOW(),
  accepted_at timestamptz,
  starts_at timestamptz,
  ends_at timestamptz,
  completed_at timestamptz,
  winner_user_id uuid REFERENCES users(id),
  created_at timestamptz NOT NULL DEFAULT NOW(),
  CHECK (stream_a_id <> stream_b_id),
  CHECK (host_a_id <> host_b_id),
  CHECK (invited_by = host_a_id OR invited_by = host_b_id),
  CHECK (ends_at IS NULL OR starts_at IS NULL OR ends_at >= starts_at)
);

CREATE UNIQUE INDEX IF NOT EXISTS live_pk_one_active_pair
  ON live_pk_matches(LEAST(host_a_id, host_b_id), GREATEST(host_a_id, host_b_id))
  WHERE status IN ('pending','countdown','active');
CREATE INDEX IF NOT EXISTS live_pk_match_status_idx
  ON live_pk_matches(status, created_at DESC);

CREATE TABLE IF NOT EXISTS live_pk_gift_contributions (
  id bigserial PRIMARY KEY,
  match_id uuid NOT NULL REFERENCES live_pk_matches(id) ON DELETE CASCADE,
  gift_event_id bigint NOT NULL UNIQUE REFERENCES live_stream_gift_events(id) ON DELETE RESTRICT,
  credited_host_id uuid NOT NULL REFERENCES users(id),
  points bigint NOT NULL CHECK (points > 0),
  created_at timestamptz NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS live_pk_contributions_match_idx
  ON live_pk_gift_contributions(match_id, id);

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE
  live_streams, live_stream_viewers, live_stream_messages, live_stream_likes,
  live_stream_user_moderation, live_stream_reports, live_stream_gift_events,
  live_stream_agency_earnings, live_pk_matches, live_pk_gift_contributions
TO :"app_role";

GRANT USAGE, SELECT ON SEQUENCE
  live_stream_messages_id_seq, live_stream_user_moderation_id_seq,
  live_stream_reports_id_seq, live_stream_gift_events_id_seq,
  live_stream_agency_earnings_id_seq, live_pk_gift_contributions_id_seq
TO :"app_role";

COMMIT;
