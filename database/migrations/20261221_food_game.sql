-- BAK LIVE Greedy food game schema.
-- Apply only after checking the existing database schema. IF NOT EXISTS preserves existing tables.
BEGIN;

CREATE TABLE IF NOT EXISTS food_game_options (
    id BIGSERIAL PRIMARY KEY,
    option_key TEXT NOT NULL UNIQUE,
    display_name_ar TEXT NOT NULL,
    emoji TEXT NOT NULL,
    multiplier NUMERIC(10,2) NOT NULL CHECK (multiplier >= 0),
    sort_order SMALLINT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS food_game_rounds (
    id BIGSERIAL PRIMARY KEY,
    round_number BIGINT NOT NULL UNIQUE,
    status TEXT NOT NULL DEFAULT 'betting' CHECK (status IN ('betting','locked','completed','cancelled')),
    opens_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    closes_at TIMESTAMPTZ NOT NULL,
    winning_option_id BIGINT REFERENCES food_game_options(id),
    total_stake BIGINT NOT NULL DEFAULT 0 CHECK (total_stake >= 0),
    total_payout BIGINT NOT NULL DEFAULT 0 CHECK (total_payout >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS food_game_entries (
    id BIGSERIAL PRIMARY KEY,
    round_id BIGINT NOT NULL REFERENCES food_game_rounds(id) ON DELETE CASCADE,
    user_id TEXT NOT NULL,
    option_id BIGINT NOT NULL REFERENCES food_game_options(id),
    stake BIGINT NOT NULL CHECK (stake > 0),
    payout BIGINT NOT NULL DEFAULT 0 CHECK (payout >= 0),
    status TEXT NOT NULL DEFAULT 'accepted' CHECK (status IN ('accepted','won','lost','refunded')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS food_game_results (
    id BIGSERIAL PRIMARY KEY,
    round_id BIGINT NOT NULL UNIQUE REFERENCES food_game_rounds(id) ON DELETE CASCADE,
    winning_option_id BIGINT NOT NULL REFERENCES food_game_options(id),
    total_stake BIGINT NOT NULL DEFAULT 0,
    total_payout BIGINT NOT NULL DEFAULT 0,
    server_proof TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS food_game_leaderboard (
    id BIGSERIAL PRIMARY KEY,
    period_start DATE NOT NULL,
    user_id TEXT NOT NULL,
    rounds_played BIGINT NOT NULL DEFAULT 0,
    wins BIGINT NOT NULL DEFAULT 0,
    total_stake BIGINT NOT NULL DEFAULT 0,
    total_payout BIGINT NOT NULL DEFAULT 0,
    net_result BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (period_start, user_id)
);

CREATE INDEX IF NOT EXISTS food_game_rounds_status_close_idx
    ON food_game_rounds(status, closes_at DESC);
CREATE INDEX IF NOT EXISTS food_game_entries_round_idx
    ON food_game_entries(round_id, created_at DESC);
CREATE INDEX IF NOT EXISTS food_game_entries_user_idx
    ON food_game_entries(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS food_game_leaderboard_period_idx
    ON food_game_leaderboard(period_start, net_result DESC);

INSERT INTO food_game_options (option_key, display_name_ar, emoji, multiplier, sort_order)
VALUES
 ('tomato','طماطم','🍅',2.00,1),
 ('lettuce','خس','🥬',2.00,2),
 ('corn','ذرة','🌽',3.00,3),
 ('carrot','جزر','🥕',3.00,4),
 ('meat','لحم','🥩',4.00,5),
 ('chicken','دجاج','🍗',4.00,6),
 ('salad','سلطة','🥗',5.00,7),
 ('pizza','بيتزا','🍕',6.00,8)
ON CONFLICT (option_key) DO NOTHING;

COMMIT;
