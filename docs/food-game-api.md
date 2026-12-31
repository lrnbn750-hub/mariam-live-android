# Greedy game API contract (BAK LIVE)

The Android screen calls these authenticated endpoints. Do not enable betting until the backend implements them with database transactions and wallet-ledger integration.

## GET /api/games/greedy/state
Returns:
- `round`: id, round_number, status, closes_at
- `options`: id, option_key, display_name_ar, emoji, multiplier, sort_order
- `wallet`: authoritative spendable coin balance
- `recent_results`: recent completed round results
- `leaderboard`: current period top players

## POST /api/games/greedy/entries
Body: `{ "round_id": 123, "option_id": 1, "stake": 10 }`
The server must authenticate the user, lock the round and wallet rows, verify the round is open and stake is permitted, debit the wallet exactly once, write the entry and wallet ledger record in one transaction, and return the authoritative updated wallet balance. Reject duplicate/replayed requests with an idempotency key.

## Settlement requirements
- The server, not Android, selects the winning option using a cryptographically secure RNG.
- Persist the result before the client animates the wheel.
- Settle entries and wallet credits atomically; enforce caps and prevent negative balances.
- Store an auditable server proof and expose only safe result data to clients.
- Never trust client-supplied multiplier, payout, balance, winner, or timer.
