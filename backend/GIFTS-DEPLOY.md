# BAK LIVE gifts backend deployment

This repository contains the additive migration and route module. The production backend currently lives at `/opt/mariam-live/backend`, so do not run this against production until the migration and route have been reviewed and backed up.

## Files
- `gifts-migration.sql`: creates the gift catalog and room event feed.
- `gifts-route.js`: authenticated catalog, send, and room event-feed endpoints.

## Install on the backend host
1. Back up the database and `src/server.js`.
2. Copy `gifts-migration.sql` to the backend host and apply it using the same PostgreSQL connection settings as the app.
3. Copy `gifts-route.js` to `src/routes/gifts.js`.
4. Register the route beside the existing wallet and voice-room routes:
   `require("./routes/gifts")(app, db, authenticateToken);`
5. Run a JavaScript syntax check and test with two test accounts in a private test room before restarting the production PM2 process.

## Gift economy

The approved support conversion is 1,000 spendable coins = $5.00 and awards 1,000 diamonds to the host. The host receives 50% ($2.50). If the host belongs to an approved agency, the agency owner receives 12% ($0.60) and the platform receives 38% ($1.90). If the host has no approved agency, the platform receives the remaining 50% ($2.50). Agency commissions are credited atomically to the approved agency owner's withdrawable USD-cent balance and recorded in wallet transactions.

Apply `gift-agency-revenue-migration.sql` after confirming the agency application and membership migrations are present. Deploy the matching `gifts-route.js`. Back up the production database first, then verify a test gift with both an agency member and a non-agency host before enabling sending.

## Important
The starter catalog currently has empty `animation_url` values. Upload licensed, tested animation assets and update those URLs before enabling the gift UI. The room feed is cursor-based polling; a LiveKit data broadcast can replace it later if desired. No Android APK build or production deployment is included in this commit.


## Updated BAK LIVE catalog (2026-11-14)
The end of `gifts-migration.sql` now deactivates the unwanted car, lion, plane, and castle entries; keeps Rose and Aladdin; and adds lollipop, donut, magic star, pink kiss, royal bell, ruby ring, and royal crown. The new Android vector artwork is mapped by gift ID for both the picker and received-gift display.

Apply the updated SQL migration to the backend database before expecting the new catalog to appear in the app. This repository change does not automatically alter the production database. Back up the database first, then run the migration using the production backend's configured PostgreSQL connection. Verify `GET /api/gifts` returns the active catalog before testing gift sending.
