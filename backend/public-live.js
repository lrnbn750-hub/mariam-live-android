const { AccessToken, RoomServiceClient, TrackSource } = require("livekit-server-sdk");
const crypto = require("crypto");

module.exports = function registerPublicLiveRoutes(app, db, authenticateToken) {
  const liveKitUrl = process.env.LIVEKIT_URL || "wss://voicenokiraq.duckdns.org";
  const apiKey = process.env.LIVEKIT_API_KEY;
  const apiSecret = process.env.LIVEKIT_API_SECRET;
  const roomService = apiKey && apiSecret
    ? new RoomServiceClient(liveKitUrl, apiKey, apiSecret)
    : null;

  const idPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
  const validId = value => idPattern.test(String(value || ""));
  const text = (value, max) => String(value == null ? "" : value).trim().slice(0, max);
  const fail = (res, status, error) => res.status(status).json({ error });

  async function endStalePublicStream(streamId, reason) {
    const client = await db.connect();
    let roomName = "";
    try {
      await client.query("BEGIN");
      const ended = await client.query(
        `UPDATE live_streams
         SET status='ended',ended_at=NOW(),end_reason=$2,viewer_count=0,updated_at=NOW()
         WHERE id=$1 AND status='live'
           AND last_heartbeat_at < NOW()-INTERVAL '30 seconds'
         RETURNING livekit_room_name`,
        [streamId, reason]
      );
      if (!ended.rows.length) {
        await client.query("COMMIT");
        return false;
      }
      roomName = ended.rows[0].livekit_room_name;
      await client.query("DELETE FROM live_stream_viewers WHERE stream_id=$1", [streamId]);
      await client.query(
        `UPDATE live_pk_matches
         SET status=CASE WHEN status='active' THEN 'completed' ELSE 'cancelled' END,
             completed_at=NOW(),
             winner_user_id=CASE
               WHEN status='active' AND score_a>score_b THEN host_a_id
               WHEN status='active' AND score_b>score_a THEN host_b_id
               ELSE NULL END
         WHERE (stream_a_id=$1 OR stream_b_id=$1)
           AND status IN ('pending','countdown','active')`,
        [streamId]
      );
      await client.query("COMMIT");
    } catch (error) {
      try { await client.query("ROLLBACK"); } catch (_) {}
      throw error;
    } finally {
      client.release();
    }

    if (roomService && roomName) {
      try { await roomService.deleteRoom(roomName); }
      catch (error) { console.warn("Delete stale public live room:", error.message); }
    }
    console.log("Ended stale public live stream:", String(streamId), reason);
    return true;
  }

  let publicLiveCleanupRunning = false;
  const cleanupStalePublicLive = async () => {
    if (publicLiveCleanupRunning) return;
    publicLiveCleanupRunning = true;
    try {
      const staleHosts = await db.query(
        `SELECT id FROM live_streams
         WHERE status='live'
           AND last_heartbeat_at < NOW()-INTERVAL '30 seconds'
         ORDER BY last_heartbeat_at ASC
         LIMIT 100`
      );
      for (const stream of staleHosts.rows) {
        await endStalePublicStream(stream.id, "host_timeout");
      }

      await db.query(
        `WITH expired AS (
           DELETE FROM live_stream_viewers
           WHERE last_seen_at < NOW()-INTERVAL '60 seconds'
           RETURNING stream_id
         ), affected AS (
           SELECT DISTINCT stream_id FROM expired
         )
         UPDATE live_streams s
         SET viewer_count=(
               SELECT COUNT(*)::int FROM live_stream_viewers v
               WHERE v.stream_id=s.id AND v.last_seen_at>NOW()-INTERVAL '45 seconds'
             ),
             updated_at=NOW()
         FROM affected a
         WHERE s.id=a.stream_id AND s.status='live'`
      );
    } catch (error) {
      console.error("Public live stale-session cleanup:", error.message);
    } finally {
      publicLiveCleanupRunning = false;
    }
  };
  const publicLiveCleanupTimer = setInterval(cleanupStalePublicLive, 10000);
  if (typeof publicLiveCleanupTimer.unref === "function") publicLiveCleanupTimer.unref();

  // Include the stable public account ID so every live header can identify its host.
  async function getStream(streamId, lock = false, client = db) {
    const result = await client.query(
      `SELECT s.*, u.public_id AS host_public_id, COALESCE(p.display_name,u.username) AS host_name, p.avatar_url
       FROM live_streams s JOIN users u ON u.id=s.host_user_id
       LEFT JOIN user_profiles p ON p.user_id=u.id
       WHERE s.id=$1 AND s.status='live' ${lock ? "FOR UPDATE OF s" : ""}`,
      [streamId]
    );
    return result.rows[0] || null;
  }

  async function moderation(streamId, userId) {
    const result = await db.query(
      `SELECT action, expires_at FROM live_stream_user_moderation
       WHERE stream_id=$1 AND user_id=$2 AND revoked_at IS NULL
         AND (expires_at IS NULL OR expires_at>NOW())
       ORDER BY created_at DESC LIMIT 10`,
      [streamId, userId]
    );
    return result.rows;
  }

  async function tokenFor(roomName, userId, publish) {
    if (!apiKey || !apiSecret) throw new Error("LiveKit credentials are not configured");
    const token = new AccessToken(apiKey, apiSecret, {
      identity: String(userId),
      ttl: "10m"
    });
    token.addGrant({
      roomJoin: true,
      room: roomName,
      canSubscribe: true,
      canPublish: !!publish,
      canPublishData: true,
      canPublishSources: publish ? [TrackSource.CAMERA, TrackSource.MICROPHONE] : []
    });
    return token.toJwt();
  }

  // Daily public camera-live leaderboard, using the same points already credited by heartbeat/comments/gifts.
  app.get("/api/public-live/trending", authenticateToken, async (req, res) => {
    try {
      const result = await db.query(
        `SELECT s.id,s.host_user_id,s.title,s.category,s.viewer_count,s.started_at,
                COALESCE(p.display_name,u.username) AS host_name,p.avatar_url,
                COALESCE(t.points,0)+COALESCE(g.gift_points,0)
                  - CASE WHEN g.last_gift_at IS NULL THEN 0
                    ELSE LEAST(COALESCE(g.gift_points,0),
                      FLOOR(GREATEST(0,EXTRACT(EPOCH FROM (NOW()-g.last_gift_at))-5)/3)::bigint)
                    END AS trend_points
         FROM live_streams s
         JOIN users u ON u.id=s.host_user_id
         LEFT JOIN user_profiles p ON p.user_id=u.id
         LEFT JOIN public_live_daily_trends t ON t.stream_id=s.id
           AND t.trend_date=(NOW() AT TIME ZONE 'Asia/Baghdad')::date
         LEFT JOIN (
           SELECT stream_id,SUM(total_coins)*10 AS gift_points,MAX(created_at) AS last_gift_at
           FROM live_stream_gift_events
           WHERE created_at >= (NOW() AT TIME ZONE 'Asia/Baghdad')::date::timestamp AT TIME ZONE 'Asia/Baghdad'
           GROUP BY stream_id
         ) g ON g.stream_id=s.id
         WHERE s.status='live'
           AND s.last_heartbeat_at>NOW()-INTERVAL '40 seconds'
         ORDER BY trend_points DESC,s.viewer_count DESC,s.started_at ASC
         LIMIT 100`
      );
      return res.json({ streams: result.rows });
    } catch (error) {
      console.error("Public live trending:", error.message);
      return fail(res, 500, "Could not load public live trend");
    }
  });

  // Public stream discovery. Counts are leases refreshed by viewer heartbeats.
  app.get("/api/public-live/streams", authenticateToken, async (req, res) => {
    try {
      const result = await db.query(
        `SELECT s.id,s.host_user_id,s.livekit_room_name,s.title,s.category,s.is_announcement,(SELECT COUNT(*)::int FROM live_stream_viewers v WHERE v.stream_id=s.id AND v.last_seen_at>NOW()-INTERVAL '45 seconds') AS viewer_count,s.likes_count,s.started_at,
                COALESCE(p.display_name,u.username) AS host_name,p.avatar_url
         FROM live_streams s JOIN users u ON u.id=s.host_user_id
         LEFT JOIN user_profiles p ON p.user_id=u.id
         WHERE s.status='live'
           AND s.last_heartbeat_at>NOW()-INTERVAL '40 seconds'
         ORDER BY s.started_at DESC LIMIT 100`
      );
      return res.json({ streams: result.rows });
    } catch (error) {
      console.error("Public live list:", error.message);
      return fail(res, 500, "Could not load live streams");
    }
  });

  // Start a standalone public camera stream. This never creates or joins voice_rooms.
  app.post("/api/public-live/streams", authenticateToken, async (req, res) => {
    const title = text(req.body && req.body.title, 120);
    const allowedCategories = new Set(["chat","dating","games","interests","emotional"]);
    const requestedCategory = text(req.body && req.body.category, 24);
    const category = allowedCategories.has(requestedCategory) ? requestedCategory : "chat";
    const isAnnouncement = req.body && req.body.is_announcement === true;
    if (!apiKey || !apiSecret) return fail(res, 503, "LiveKit is not configured");
    const streamId = crypto.randomUUID();
    const roomName = "public_live_" + streamId;
    try {
      const active = await db.query(
        "SELECT id FROM live_streams WHERE host_user_id=$1 AND status='live' LIMIT 1",
        [req.userId]
      );
      if (active.rows.length) return fail(res, 409, "You already have an active public live stream");
      const result = await db.query(
        `INSERT INTO live_streams(id,host_user_id,livekit_room_name,title,category,is_announcement)
         VALUES($1,$2,$3,$4,$5,$6)
         RETURNING id,host_user_id,livekit_room_name,title,category,is_announcement,status,viewer_count,likes_count,started_at`,
        [streamId, req.userId, roomName, title, category, isAnnouncement]
      );
      const hostProfile = await db.query(
        `SELECT u.public_id AS host_public_id, COALESCE(p.display_name,u.username) AS host_name,p.avatar_url
         FROM users u LEFT JOIN user_profiles p ON p.user_id=u.id
         WHERE u.id=$1`,
        [req.userId]
      );
      const participantToken = await tokenFor(roomName, req.userId, true);
      return res.status(201).json({
        stream: { ...result.rows[0], ...(hostProfile.rows[0] || {}) },
        serverUrl: liveKitUrl,
        participantToken,
        role: "host"
      });
    } catch (error) {
      if (error.code === "23505") return fail(res, 409, "You already have an active public live stream");
      console.error("Start public live:", error.message);
      return fail(res, 500, "Could not start public live stream");
    }
  });

  // Issue a viewer token; only the stream owner receives publish permissions.
  app.post("/api/public-live/streams/:streamId/join", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    try {
      const stream = await getStream(streamId);
      if (!stream) return fail(res, 404, "Live stream not found");
      const isHost = String(stream.host_user_id) === String(req.userId);
      if (isHost) {
        // If the owner returns to their own live card, renew the host lease immediately.
        await db.query(
          "UPDATE live_streams SET last_heartbeat_at=NOW(),updated_at=NOW() WHERE id=$1 AND status='live'",
          [streamId]
        );
      } else {
        const actions = await moderation(streamId, req.userId);
        if (actions.some(x => x.action === "ban")) return fail(res, 403, "You are blocked from this live stream");
        await db.query(
          `INSERT INTO live_stream_viewers(stream_id,user_id,joined_at,last_seen_at)
           VALUES($1,$2,NOW(),NOW())
           ON CONFLICT(stream_id,user_id) DO UPDATE SET last_seen_at=NOW()`,
          [streamId, req.userId]
        );
        await db.query(
          `UPDATE live_streams SET viewer_count=(
             SELECT COUNT(*)::int FROM live_stream_viewers
             WHERE stream_id=$1 AND last_seen_at>NOW()-INTERVAL '45 seconds'
           ),updated_at=NOW() WHERE id=$1 AND status='live'`,
          [streamId]
        );
      }
      const participantToken = await tokenFor(stream.livekit_room_name, req.userId, isHost);
      return res.json({
        stream,
        serverUrl: liveKitUrl,
        participantToken,
        role: isHost ? "host" : "viewer",
        pk: await currentMatch(streamId)
      });
    } catch (error) {
      console.error("Join public live:", error.message);
      return fail(res, 500, "Could not join public live stream");
    }
  });

  async function currentMatch(streamId) {
    const result = await db.query(
      `SELECT m.*,sa.livekit_room_name AS room_a,sb.livekit_room_name AS room_b
       FROM live_pk_matches m
       JOIN live_streams sa ON sa.id=m.stream_a_id
       JOIN live_streams sb ON sb.id=m.stream_b_id
       WHERE (m.stream_a_id=$1 OR m.stream_b_id=$1)
         AND m.status IN ('pending','countdown','active')
       ORDER BY m.created_at DESC LIMIT 1`,
      [streamId]
    );
    return result.rows[0] || null;
  }

  app.post("/api/public-live/streams/:streamId/heartbeat", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    try {
      const stream = await getStream(streamId);
      if (!stream) return fail(res, 404, "Live stream not found");
      if (String(stream.host_user_id) === String(req.userId)) {
        await db.query(
          "UPDATE live_streams SET last_heartbeat_at=NOW(),updated_at=NOW() WHERE id=$1 AND status='live'",
          [streamId]
        );
      } else {
        const actions = await moderation(streamId, req.userId);
        if (actions.some(x => x.action === "ban")) return fail(res, 403, "You are blocked from this live stream");
        await db.query(
          "UPDATE live_stream_viewers SET last_seen_at=NOW() WHERE stream_id=$1 AND user_id=$2",
          [streamId, req.userId]
        );
      }
      const count = await db.query(
        `UPDATE live_streams SET viewer_count=(
           SELECT COUNT(*)::int FROM live_stream_viewers
           WHERE stream_id=$1 AND last_seen_at>NOW()-INTERVAL '45 seconds'
         ),updated_at=NOW() WHERE id=$1 AND status='live'
         RETURNING viewer_count,likes_count`,
        [streamId]
      );
      // Public camera-live trend follows the voice-room scoring rules:
      // host on-air time: 5 points/minute; comments: 2 points each (max 10/user/minute);
      // gifts: 10 points per coin, with the same inactivity decay as voice rooms.
      if (String(stream.host_user_id) === String(req.userId)) {
        try {
          const client = await db.connect();
          try {
            await client.query("BEGIN");
          const dayResult = await client.query("SELECT (NOW() AT TIME ZONE 'Asia/Baghdad')::date AS trend_date");
          const trendDate = dayResult.rows[0].trend_date;
          const previous = await client.query(
            "SELECT last_seen_at FROM public_live_trend_host_sessions WHERE stream_id=$1 AND trend_date=$2 FOR UPDATE",
            [streamId, trendDate]
          );
          const now = new Date();
          const last = previous.rows[0] ? new Date(previous.rows[0].last_seen_at) : now;
          const seconds = Math.max(0, Math.min(90, Math.floor((now.getTime() - last.getTime()) / 1000)));
          await client.query(
            `INSERT INTO public_live_trend_host_sessions(stream_id,trend_date,last_seen_at)
             VALUES($1,$2,NOW())
             ON CONFLICT(stream_id,trend_date) DO UPDATE SET last_seen_at=NOW()`,
            [streamId, trendDate]
          );
          if (seconds > 0) {
            await client.query(
              `INSERT INTO public_live_daily_trends(stream_id,trend_date,host_seconds,points)
               VALUES($1,$2,$3,FLOOR($3::numeric/60)*5)
               ON CONFLICT(stream_id,trend_date) DO UPDATE SET
                 host_seconds=public_live_daily_trends.host_seconds+$3,
                 points=public_live_daily_trends.points+
                   (FLOOR((public_live_daily_trends.host_seconds+$3)/60)-FLOOR(public_live_daily_trends.host_seconds/60))*5,
                 updated_at=NOW()`,
              [streamId, trendDate, seconds]
            );
          }
            await client.query("COMMIT");
          } catch (error) {
            await client.query("ROLLBACK").catch(() => {});
            throw error;
          } finally {
            client.release();
          }
        } catch (trendError) {
          // Trend tables are auxiliary; a missing/unavailable trend migration
          // must never break the live heartbeat or disconnect the host.
          console.error("Public live host trend update skipped:", trendError.message);
        }
      }
      const topViewers = await db.query(
        `SELECT v.user_id,COALESCE(p.display_name,u.username) AS display_name,p.avatar_url
         FROM live_stream_viewers v
         JOIN users u ON u.id=v.user_id
         LEFT JOIN user_profiles p ON p.user_id=u.id
         WHERE v.stream_id=$1 AND v.last_seen_at>NOW()-INTERVAL '45 seconds'
         ORDER BY v.joined_at ASC
         LIMIT 50`,
        [streamId]
      );
      let trendPoints = 0;
      let regionRank = 1;
      try {
        const trend = await db.query(
          `SELECT
             COALESCE(t.points,0)
             + COALESCE(g.gift_points,0)
             - CASE WHEN g.last_gift_at IS NULL THEN 0
               ELSE LEAST(COALESCE(g.gift_points,0),
                 FLOOR(GREATEST(0,EXTRACT(EPOCH FROM (NOW()-g.last_gift_at))-5)/3)::bigint)
               END AS trend_points
           FROM (SELECT 1) seed
           LEFT JOIN public_live_daily_trends t ON t.stream_id=$1
             AND t.trend_date=(NOW() AT TIME ZONE 'Asia/Baghdad')::date
           LEFT JOIN (
             SELECT stream_id, SUM(total_coins)*10 AS gift_points, MAX(created_at) AS last_gift_at
             FROM live_stream_gift_events
             WHERE stream_id=$1 AND created_at >= (NOW() AT TIME ZONE 'Asia/Baghdad')::date::timestamp AT TIME ZONE 'Asia/Baghdad'
             GROUP BY stream_id
           ) g ON g.stream_id=$1`,
          [streamId]
        );
        trendPoints = Number(trend.rows[0]?.trend_points || 0);
        const rankResult = await db.query(
          `SELECT COUNT(*)::int+1 AS region_rank FROM live_streams s
           LEFT JOIN public_live_daily_trends t ON t.stream_id=s.id
             AND t.trend_date=(NOW() AT TIME ZONE 'Asia/Baghdad')::date
           LEFT JOIN (
             SELECT stream_id,SUM(total_coins)*10 AS gift_points,MAX(created_at) AS last_gift_at
             FROM live_stream_gift_events
             WHERE created_at >= (NOW() AT TIME ZONE 'Asia/Baghdad')::date::timestamp AT TIME ZONE 'Asia/Baghdad'
             GROUP BY stream_id
           ) g ON g.stream_id=s.id
           WHERE s.status='live' AND s.id<>$1
             AND (COALESCE(t.points,0)+COALESCE(g.gift_points,0)
               - CASE WHEN g.last_gift_at IS NULL THEN 0 ELSE LEAST(COALESCE(g.gift_points,0),
                 FLOOR(GREATEST(0,EXTRACT(EPOCH FROM (NOW()-g.last_gift_at))-5)/3)::bigint) END) > $2`,
          [streamId, trendPoints]
        );
        regionRank = rankResult.rows[0]?.region_rank || 1;
      } catch (trendError) {
        // Keep viewer/host heartbeat healthy while optional trend tables are unavailable.
        console.error("Public live trend summary skipped:", trendError.message);
      }
      return res.json({
        ok: true,
        ...count.rows[0],
        host_name: stream.host_name,
        host_public_id: stream.host_public_id,
        host_avatar_url: stream.avatar_url,
        top_viewers: topViewers.rows,
        trend_points: trendPoints,
        region_rank: regionRank
      });
    } catch (error) {
      console.error("Public live heartbeat:", error.message);
      return fail(res, 500, "Heartbeat failed");
    }
  });

  app.post("/api/public-live/streams/:streamId/leave", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    try {
      await db.query("DELETE FROM live_stream_viewers WHERE stream_id=$1 AND user_id=$2", [streamId, req.userId]);
      const count = await db.query(
        `UPDATE live_streams SET viewer_count=(
           SELECT COUNT(*)::int FROM live_stream_viewers
           WHERE stream_id=$1 AND last_seen_at>NOW()-INTERVAL '45 seconds'
         ),updated_at=NOW() WHERE id=$1 AND status='live' RETURNING viewer_count`,
        [streamId]
      );
      return res.json({ ok: true, viewer_count: count.rows[0] ? count.rows[0].viewer_count : 0 });
    } catch (error) {
      console.error("Leave public live:", error.message);
      return fail(res, 500, "Could not leave stream");
    }
  });

  app.post("/api/public-live/streams/:streamId/end", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    try {
      const result = await db.query(
        `UPDATE live_streams SET status='ended',ended_at=NOW(),viewer_count=0,updated_at=NOW()
         WHERE id=$1 AND host_user_id=$2 AND status='live'
         RETURNING livekit_room_name`,
        [streamId, req.userId]
      );
      if (!result.rows.length) return fail(res, 404, "Active stream not found or you are not its host");
      await db.query("DELETE FROM live_stream_viewers WHERE stream_id=$1", [streamId]);
      await db.query("UPDATE live_pk_matches SET status=CASE WHEN status='active' THEN 'completed' ELSE 'cancelled' END, completed_at=NOW(), winner_user_id=CASE WHEN status='active' AND score_a>score_b THEN host_a_id WHEN status='active' AND score_b>score_a THEN host_b_id ELSE NULL END WHERE (stream_a_id=$1 OR stream_b_id=$1) AND status IN ('pending','countdown','active')", [streamId]);
      if (roomService) {
        try { await roomService.deleteRoom(result.rows[0].livekit_room_name); }
        catch (error) { console.warn("Delete public live room:", error.message); }
      }
      return res.json({ ok: true, ended: true });
    } catch (error) {
      console.error("End public live:", error.message);
      return fail(res, 500, "Could not end public live stream");
    }
  });

  app.get("/api/public-live/streams/:streamId/messages", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    try {
      if (!(await getStream(streamId))) return fail(res, 404, "Live stream not found");
      const result = await db.query(
        `SELECT * FROM (
           SELECT m.id,m.user_id,m.message,m.created_at,
                  COALESCE(p.display_name,u.username) AS display_name,p.avatar_url
           FROM live_stream_messages m JOIN users u ON u.id=m.user_id
           LEFT JOIN user_profiles p ON p.user_id=u.id
           WHERE m.stream_id=$1 ORDER BY m.id DESC LIMIT 50
         ) recent ORDER BY id ASC`,
        [streamId]
      );
      return res.json({ messages: result.rows });
    } catch (error) {
      console.error("Public live messages:", error.message);
      return fail(res, 500, "Could not load comments");
    }
  });

  app.post("/api/public-live/streams/:streamId/messages", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    const message = text(req.body && req.body.message, 500);
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    if (!message) return fail(res, 400, "Comment cannot be empty");
    try {
      const stream = await getStream(streamId);
      if (!stream) return fail(res, 404, "Live stream not found");
      const actions = await moderation(streamId, req.userId);
      if (actions.some(x => x.action === "ban")) return fail(res, 403, "You are blocked from this live stream");
      if (actions.some(x => x.action === "mute")) return fail(res, 403, "You are muted in this live stream");
      const recent = await db.query(
        "SELECT created_at FROM live_stream_messages WHERE stream_id=$1 AND user_id=$2 ORDER BY id DESC LIMIT 1",
        [streamId, req.userId]
      );
      if (recent.rows.length && Date.now()-new Date(recent.rows[0].created_at).getTime()<900) {
        return fail(res, 429, "Please wait before sending another comment");
      }
      const result = await db.query(
        "INSERT INTO live_stream_messages(stream_id,user_id,message) VALUES($1,$2,$3) RETURNING id,user_id,message,created_at",
        [streamId, req.userId, message]
      );
      // Comment delivery is primary; trend scoring is best-effort only.
      try {
        const minuteBucket = Math.floor(Date.now() / 60000);
        const credited = await db.query(
          `INSERT INTO public_live_trend_message_minutes(stream_id,user_id,minute_bucket,message_count)
           VALUES($1,$2,$3,1)
           ON CONFLICT(stream_id,user_id,minute_bucket) DO UPDATE
             SET message_count=public_live_trend_message_minutes.message_count+1
             WHERE public_live_trend_message_minutes.message_count<10
           RETURNING stream_id`,
          [streamId, req.userId, minuteBucket]
        );
        if (credited.rows.length) {
          await db.query(
            `INSERT INTO public_live_daily_trends(stream_id,trend_date,comment_count,points)
             VALUES($1,(NOW() AT TIME ZONE 'Asia/Baghdad')::date,1,2)
             ON CONFLICT(stream_id,trend_date) DO UPDATE SET
               comment_count=public_live_daily_trends.comment_count+1,
               points=public_live_daily_trends.points+2,updated_at=NOW()`,
            [streamId]
          );
        }
      } catch (trendError) {
        console.error("Public live comment trend credit skipped:", trendError.message);
      }
      return res.status(201).json({ message: result.rows[0] });
    } catch (error) {
      console.error("Send public live comment:", error.message);
      return fail(res, 500, "Could not send comment");
    }
  });

  app.post("/api/public-live/streams/:streamId/like", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    try {
      if (!(await getStream(streamId))) return fail(res, 404, "Live stream not found");
      const inserted = await db.query(
        "INSERT INTO live_stream_likes(stream_id,user_id) VALUES($1,$2) ON CONFLICT DO NOTHING RETURNING stream_id",
        [streamId, req.userId]
      );
      const result = await db.query(
        "UPDATE live_streams SET likes_count=(SELECT COUNT(*) FROM live_stream_likes WHERE stream_id=$1),updated_at=NOW() WHERE id=$1 RETURNING likes_count",
        [streamId]
      );
      return res.json({ liked: inserted.rows.length > 0, likes_count: result.rows[0].likes_count });
    } catch (error) {
      console.error("Like public live:", error.message);
      return fail(res, 500, "Could not like stream");
    }
  });

  // Return the authenticated host's current PK (invitation or running match).
  app.get("/api/public-live/pk/current", authenticateToken, async (req, res) => {
    try {
      await db.query("UPDATE live_pk_matches SET status='expired',completed_at=NOW() WHERE status='pending' AND invited_at<=NOW()-INTERVAL '30 seconds'");
      const result = await db.query(
        `SELECT m.*,sa.livekit_room_name AS room_a,sb.livekit_room_name AS room_b,
                sa.title AS title_a,sb.title AS title_b,
                COALESCE(pa.display_name,ua.username) AS name_a,
                COALESCE(pb.display_name,ub.username) AS name_b,
                (EXTRACT(EPOCH FROM m.starts_at)*1000)::bigint AS starts_at_ms,
                (EXTRACT(EPOCH FROM m.ends_at)*1000)::bigint AS ends_at_ms
         FROM live_pk_matches m
         JOIN live_streams sa ON sa.id=m.stream_a_id
         JOIN live_streams sb ON sb.id=m.stream_b_id
         JOIN users ua ON ua.id=m.host_a_id JOIN users ub ON ub.id=m.host_b_id
         LEFT JOIN user_profiles pa ON pa.user_id=ua.id
         LEFT JOIN user_profiles pb ON pb.user_id=ub.id
         WHERE ((m.host_a_id=$1 OR m.host_b_id=$1)
             OR ($2<>'' AND (m.stream_a_id=$2 OR m.stream_b_id=$2)
                 AND EXISTS (SELECT 1 FROM live_stream_viewers v
                             WHERE v.stream_id=$2 AND v.user_id=$1
                               AND v.last_seen_at>NOW()-INTERVAL '45 seconds')))
           AND (m.status IN ('pending','countdown','active')
             OR (m.status IN ('completed','rejected','expired','cancelled')
                 AND m.completed_at>NOW()-INTERVAL '2 minutes'))
         ORDER BY m.created_at DESC LIMIT 1`,
        [req.userId, text(req.query.stream_id, 64)]
      );
      return res.json({ match: result.rows[0] || null });
    } catch (error) {
      console.error("Current PK:", error.message);
      return fail(res, 500, "Could not load current PK");
    }
  });

  // PK invitation: each host keeps their original public stream. Viewers subscribe
  // to both room names while the matchup is active; no voice room is involved.
  app.post("/api/public-live/pk/invite", authenticateToken, async (req, res) => {
    const targetStreamId = text(req.body && req.body.target_stream_id, 64);
    if (!validId(targetStreamId)) return fail(res, 400, "Invalid target stream");
    try {
      const own = await db.query(
        "SELECT id,host_user_id FROM live_streams WHERE host_user_id=$1 AND status='live' LIMIT 1",
        [req.userId]
      );
      if (!own.rows.length) return fail(res, 409, "Start your public live stream before inviting");
      const target = await getStream(targetStreamId);
      if (!target) return fail(res, 404, "Target live stream not found");
      if (String(target.host_user_id) === String(req.userId)) return fail(res, 400, "You cannot invite yourself");
      await db.query("UPDATE live_pk_matches SET status='expired',completed_at=NOW() WHERE status='pending' AND invited_at<=NOW()-INTERVAL '30 seconds'");
      const result = await db.query(
        `INSERT INTO live_pk_matches(stream_a_id,stream_b_id,host_a_id,host_b_id,invited_by)
         VALUES($1,$2,$3,$4,$3) RETURNING *`,
        [own.rows[0].id,target.id,req.userId,target.host_user_id]
      );
      return res.status(201).json({ match: result.rows[0], expires_in_seconds: 30 });
    } catch (error) {
      if (error.code === "23505") return fail(res, 409, "One of the hosts already has a pending or active PK");
      console.error("Create PK invite:", error.message);
      return fail(res, 500, "Could not send PK invitation");
    }
  });

  app.post("/api/public-live/pk/:matchId/accept", authenticateToken, async (req, res) => {
    const matchId = req.params.matchId;
    if (!validId(matchId)) return fail(res, 400, "Invalid PK ID");
    try {
      const result = await db.query(
        `UPDATE live_pk_matches SET status='countdown',accepted_at=NOW(),
           starts_at=NOW()+INTERVAL '5 seconds',ends_at=NOW()+INTERVAL '5 minutes 5 seconds'
         WHERE id=$1 AND host_b_id=$2 AND status='pending'
           AND invited_at>NOW()-INTERVAL '30 seconds'
         RETURNING *`,
        [matchId, req.userId]
      );
      if (!result.rows.length) return fail(res, 404, "PK invitation expired or unavailable");
      return res.json({ match: result.rows[0], countdown_seconds: 5, duration_seconds: 300 });
    } catch (error) {
      console.error("Accept PK:", error.message);
      return fail(res, 500, "Could not accept PK");
    }
  });

  app.post("/api/public-live/pk/:matchId/reject", authenticateToken, async (req, res) => {
    const matchId = req.params.matchId;
    if (!validId(matchId)) return fail(res, 400, "Invalid PK ID");
    try {
      const result = await db.query(
        `UPDATE live_pk_matches SET status='rejected',completed_at=NOW()
         WHERE id=$1 AND host_b_id=$2 AND status='pending' RETURNING id`,
        [matchId, req.userId]
      );
      if (!result.rows.length) return fail(res, 404, "PK invitation not found");
      return res.json({ ok: true, status: "rejected" });
    } catch (error) {
      console.error("Reject PK:", error.message);
      return fail(res, 500, "Could not reject PK");
    }
  });

  app.post("/api/public-live/pk/:matchId/cancel", authenticateToken, async (req, res) => {
    const matchId = req.params.matchId;
    if (!validId(matchId)) return fail(res, 400, "Invalid PK ID");
    try {
      const result = await db.query(
        `UPDATE live_pk_matches
         SET status='cancelled',completed_at=NOW()
         WHERE id=$1 AND host_a_id=$2 AND status='pending'
         RETURNING id,status,completed_at`,
        [matchId, req.userId]
      );
      if (!result.rows.length) return fail(res, 404, "Pending PK invitation not found");
      return res.json({ ok: true, match: result.rows[0] });
    } catch (error) {
      console.error("Cancel PK invite:", error.message);
      return fail(res, 500, "Could not cancel PK invitation");
    }
  });

  app.post("/api/public-live/pk/:matchId/end", authenticateToken, async (req, res) => {
    const matchId = req.params.matchId;
    if (!validId(matchId)) return fail(res, 400, "Invalid PK ID");
    try {
      const result = await db.query(
        `UPDATE live_pk_matches
         SET status='completed',completed_at=NOW(),
             winner_user_id=CASE
               WHEN score_a>score_b THEN host_a_id
               WHEN score_b>score_a THEN host_b_id
               ELSE NULL END
         WHERE id=$1 AND (host_a_id=$2 OR host_b_id=$2)
           AND status IN ('countdown','active')
         RETURNING id,status,score_a,score_b,winner_user_id,completed_at`,
        [matchId, req.userId]
      );
      if (!result.rows.length) return fail(res, 404, "Active PK match not found or not owned by this user");
      return res.json({ ok: true, match: result.rows[0] });
    } catch (error) {
      console.error("End PK:", error.message);
      return fail(res, 500, "Could not end PK");
    }
  });

  // Issue read-only LiveKit credentials for both rooms in an accepted PK match.
  app.post("/api/public-live/pk/:matchId/join", authenticateToken, async (req, res) => {
    const matchId = req.params.matchId;
    if (!validId(matchId)) return fail(res, 400, "Invalid PK ID");
    try {
      const result = await db.query(
        `SELECT m.*,sa.livekit_room_name AS room_a,sb.livekit_room_name AS room_b
         FROM live_pk_matches m
         JOIN live_streams sa ON sa.id=m.stream_a_id AND sa.status='live'
         JOIN live_streams sb ON sb.id=m.stream_b_id AND sb.status='live'
         WHERE m.id=$1 AND m.status IN ('countdown','active')
         LIMIT 1`,
        [matchId]
      );
      if (!result.rows.length) return fail(res, 404, "Active PK match not found");
      const m = result.rows[0];
      const isHost = String(m.host_a_id) === String(req.userId) || String(m.host_b_id) === String(req.userId);
      let isViewer = false;
      if (!isHost) {
        const viewer = await db.query(
          `SELECT 1 FROM live_stream_viewers
           WHERE user_id=$1 AND stream_id IN ($2,$3)
             AND last_seen_at>NOW()-INTERVAL '45 seconds'
           LIMIT 1`,
          [req.userId, m.stream_a_id, m.stream_b_id]
        );
        isViewer = viewer.rows.length > 0;
      }
      if (!isHost && !isViewer) return fail(res, 403, "Not allowed to join this PK");
      const [tokenA, tokenB] = await Promise.all([
        tokenFor(m.room_a, req.userId, false),
        tokenFor(m.room_b, req.userId, false)
      ]);
      return res.json({
        match_id: m.id,
        serverUrl: liveKitUrl,
        room_a: m.room_a,
        room_b: m.room_b,
        token_a: tokenA,
        token_b: tokenB
      });
    } catch (error) {
      console.error("Join PK rooms:", error.message);
      return fail(res, 500, "Could not join PK rooms");
    }
  });

  app.get("/api/public-live/pk/:matchId", authenticateToken, async (req, res) => {
    const matchId = req.params.matchId;
    if (!validId(matchId)) return fail(res, 400, "Invalid PK ID");
    try {
      const result = await db.query(
        `UPDATE live_pk_matches SET status='active'
         WHERE id=$1 AND status='countdown' AND starts_at<=NOW()`,
        [matchId]
      );
      await db.query(
        `UPDATE live_pk_matches SET status='completed',completed_at=NOW(),
           winner_user_id=CASE WHEN score_a>score_b THEN host_a_id
                               WHEN score_b>score_a THEN host_b_id ELSE NULL END
         WHERE id=$1 AND status='active' AND ends_at<=NOW()`,
        [matchId]
      );
      const match = await db.query(
        `SELECT m.*,sa.livekit_room_name AS room_a,sb.livekit_room_name AS room_b,
                (EXTRACT(EPOCH FROM m.starts_at)*1000)::bigint AS starts_at_ms,
                (EXTRACT(EPOCH FROM m.ends_at)*1000)::bigint AS ends_at_ms
         FROM live_pk_matches m
         JOIN live_streams sa ON sa.id=m.stream_a_id
         JOIN live_streams sb ON sb.id=m.stream_b_id
         WHERE m.id=$1 LIMIT 1`,
        [matchId]
      );
      if (!match.rows.length) return fail(res, 404, "PK not found");
      const m = match.rows[0];
      if (String(m.host_a_id)!==String(req.userId) &&
          String(m.host_b_id)!==String(req.userId) &&
          ![String(m.stream_a_id),String(m.stream_b_id)].includes(String(req.query.stream_id || ""))) {
        return fail(res, 403, "Not allowed to view this PK");
      }
      return res.json({ match: m, countdown_seconds: m.status==="countdown" ? Math.max(0,Math.ceil((new Date(m.starts_at)-Date.now())/1000)) : 0 });
    } catch (error) {
      console.error("Get PK status:", error.message);
      return fail(res, 500, "Could not load PK status");
    }
  });

  // Public-live gifts reuse the same catalog, wallet rules and earnings settings as voice-room gifts.
  // Deploy this route through the public-live API workflow; gift events are isolated by stream_id.
  // Keep the gift feed cursor monotonic so clients only render newly committed events.
  // The public stream ID is kept separate from voice_rooms.room_id.
  app.get("/api/public-live/streams/:streamId/gifts", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    const afterId = Math.max(0, Number(req.query.after_id) || 0);
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    try {
      const stream = await getStream(streamId);
      if (!stream) return fail(res, 404, "Live stream not found");
      if (String(stream.host_user_id) !== String(req.userId)) {
        const viewer = await db.query(
          "SELECT 1 FROM live_stream_viewers WHERE stream_id=$1 AND user_id=$2 AND last_seen_at>NOW()-INTERVAL '45 seconds'",
          [streamId, req.userId]
        );
        if (!viewer.rows.length) return fail(res, 403, "Join this live stream before loading gifts");
      }
      const result = await db.query(
        `SELECT e.id,e.stream_id,e.stream_id AS room_id,e.sender_id,e.recipient_id,e.gift_id,
                e.quantity,e.total_coins,e.created_at,g.name,g.animation_url,
                COALESCE(sp.display_name,su.username) AS sender_name,
                COALESCE(rp.display_name,ru.username) AS recipient_name
         FROM live_stream_gift_events e
         JOIN room_gifts g ON g.gift_id=e.gift_id
         JOIN users su ON su.id=e.sender_id
         JOIN users ru ON ru.id=e.recipient_id
         LEFT JOIN user_profiles sp ON sp.user_id=su.id
         LEFT JOIN user_profiles rp ON rp.user_id=ru.id
         WHERE e.stream_id=$1 AND e.id>$2
         ORDER BY e.id ASC LIMIT 30`,
        [streamId, afterId]
      );
      return res.json({ events: result.rows });
    } catch (error) {
      console.error("Public live gift feed:", error.message);
      return fail(res, 500, "Could not load public live gifts");
    }
  });

  app.post("/api/public-live/streams/:streamId/gifts", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    const giftId = String(req.body && req.body.gift_id || "");
    const quantity = Number(req.body && req.body.quantity);
    const requestKey = String(req.body && req.body.request_id || "");
    if (!validId(streamId)) return fail(res, 400, "Invalid stream ID");
    if (!/^[a-zA-Z0-9_-]{8,100}$/.test(requestKey)) return fail(res, 400, "Invalid request ID");
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > 99) return fail(res, 400, "Quantity must be between 1 and 99");
    if (!/^[a-z0-9_-]{2,64}$/.test(giftId)) return fail(res, 400, "Invalid gift");

    const client = await db.connect();
    try {
      await client.query("BEGIN");
      const eventKey = "public-gift:" + String(req.userId) + ":" + requestKey;
      const prior = await client.query("SELECT id FROM live_stream_gift_events WHERE event_key=$1", [eventKey]);
      if (prior.rows.length) {
        await client.query("ROLLBACK");
        return fail(res, 409, "This gift request was already processed");
      }
      const stream = await getStream(streamId, true, client);
      if (!stream) {
        await client.query("ROLLBACK");
        return fail(res, 404, "Live stream is not active");
      }
      const recipientId = String(stream.host_user_id);
      if (String(req.userId) === recipientId) {
        await client.query("ROLLBACK");
        return fail(res, 400, "You cannot send a gift to yourself");
      }
      const viewer = await client.query(
        "SELECT 1 FROM live_stream_viewers WHERE stream_id=$1 AND user_id=$2 AND last_seen_at>NOW()-INTERVAL '45 seconds'",
        [streamId, req.userId]
      );
      if (!viewer.rows.length) {
        await client.query("ROLLBACK");
        return fail(res, 403, "Join this live stream before sending a gift");
      }
      const giftResult = await client.query(
        "SELECT gift_id,name,price_coins,gift_units FROM room_gifts WHERE gift_id=$1 AND active=TRUE FOR SHARE",
        [giftId]
      );
      if (!giftResult.rows.length) {
        await client.query("ROLLBACK");
        return fail(res, 404, "Gift is not available");
      }
      const gift = giftResult.rows[0];
      const settings = await client.query(
        "SELECT setting_key,setting_value FROM wallet_settings WHERE setting_key IN ('gift_earnings','platform_share')"
      );
      const config = Object.fromEntries(settings.rows.map(row => [row.setting_key, row.setting_value]));
      const unitsPerGift = Number(config.gift_earnings && config.gift_earnings.diamonds_per_gift_unit);
      const usdCentsPerUnit = Number(config.gift_earnings && config.gift_earnings.usd_cents_per_gift_unit);
      const creatorPercent = Number(config.platform_share && config.platform_share.creator_percent);
      const platformPercent = Number(config.platform_share && config.platform_share.platform_percent);
      if (![unitsPerGift, usdCentsPerUnit, creatorPercent, platformPercent].every(Number.isFinite) ||
          !Number.isInteger(unitsPerGift) || !Number.isInteger(usdCentsPerUnit) ||
          !Number.isInteger(creatorPercent) || !Number.isInteger(platformPercent) ||
          unitsPerGift <= 0 || usdCentsPerUnit <= 0 || creatorPercent < 0 || platformPercent < 0 ||
          creatorPercent + platformPercent !== 100) {
        await client.query("ROLLBACK");
        return fail(res, 503, "Gift earnings settings are not configured");
      }
      const totalCoins = BigInt(gift.price_coins) * BigInt(quantity);
      const units = BigInt(gift.gift_units) * BigInt(quantity);
      const diamonds = units * BigInt(unitsPerGift);
      const totalEarningsCents = units * BigInt(usdCentsPerUnit);
      const creatorCents = totalEarningsCents * BigInt(creatorPercent) / 100n;
      const platformCents = totalEarningsCents - creatorCents;
      if ([totalCoins, diamonds, creatorCents, platformCents].some(value => value > BigInt(Number.MAX_SAFE_INTEGER))) {
        throw new Error("Gift amount overflow");
      }

      await client.query(
        "INSERT INTO wallet_accounts(user_id) VALUES($1),($2) ON CONFLICT(user_id) DO NOTHING",
        [req.userId, recipientId]
      );
      const accounts = await client.query(
        "SELECT user_id,diamonds_balance FROM wallet_accounts WHERE user_id=ANY($1::uuid[]) ORDER BY user_id FOR UPDATE",
        [[req.userId, recipientId]]
      );
      const sender = accounts.rows.find(row => String(row.user_id) === String(req.userId));
      if (!sender || BigInt(sender.diamonds_balance) < totalCoins) {
        await client.query("ROLLBACK");
        return fail(res, 400, "Insufficient coin balance");
      }
      await client.query(
        "UPDATE wallet_accounts SET diamonds_balance=diamonds_balance-$2,updated_at=NOW() WHERE user_id=$1",
        [req.userId, totalCoins.toString()]
      );
      await client.query(
        `UPDATE wallet_accounts SET earned_diamonds=earned_diamonds+$2,
           withdrawable_usd_cents=withdrawable_usd_cents+$3,
           lifetime_earned_usd_cents=lifetime_earned_usd_cents+$3,updated_at=NOW()
         WHERE user_id=$1`,
        [recipientId, diamonds.toString(), creatorCents.toString()]
      );
      const event = await client.query(
        `INSERT INTO live_stream_gift_events
          (stream_id,sender_id,recipient_id,gift_id,quantity,total_coins,diamonds_awarded,
           creator_earnings_usd_cents,agency_id,agency_earnings_usd_cents,platform_share_usd_cents,event_key)
         VALUES($1,$2,$3,$4,$5,$6,$7,$8,NULL,0,$9,$10)
         RETURNING id,stream_id,stream_id AS room_id,sender_id,recipient_id,gift_id,quantity,total_coins,created_at`,
        [streamId,req.userId,recipientId,giftId,quantity,totalCoins.toString(),diamonds.toString(),
          creatorCents.toString(),platformCents.toString(),eventKey]
      );
      await client.query(
        `INSERT INTO wallet_transactions(user_id,transaction_type,amount,currency,status,event_key,related_user_id,metadata)
         VALUES($1,'gift_sent',$2,'diamonds','completed',$3,$4,$5)`,
        [req.userId,totalCoins.toString(),eventKey+":sender",recipientId,JSON.stringify({stream_id:streamId,gift_id:giftId,quantity})]
      );
      await client.query(
        `INSERT INTO wallet_transactions(user_id,transaction_type,amount,currency,status,event_key,related_user_id,metadata)
         VALUES($1,'gift_received',$2,'diamonds','completed',$3,$4,$5)`,
        [recipientId,diamonds.toString(),eventKey+":recipient",req.userId,
          JSON.stringify({stream_id:streamId,gift_id:giftId,quantity,creator_earnings_usd_cents:creatorCents.toString(),platform_share_usd_cents:platformCents.toString()})]
      );
      // Credit PK points only while a match is actively running.
      // Gift coin value is the PK score, credited to the live host who received it.
      const pkMatch = await client.query(
        `SELECT id,host_a_id,host_b_id
         FROM live_pk_matches
         WHERE status='active' AND ends_at>NOW()
           AND ((stream_a_id=$1 AND host_a_id=$2) OR (stream_b_id=$1 AND host_b_id=$2))
         ORDER BY created_at DESC LIMIT 1 FOR UPDATE`,
        [streamId, recipientId]
      );
      if (pkMatch.rows.length) {
        const match = pkMatch.rows[0];
        const scoreColumn = String(match.host_a_id) === recipientId ? "score_a" : "score_b";
        await client.query(
          `UPDATE live_pk_matches SET ${scoreColumn}=${scoreColumn}+$2 WHERE id=$1 AND status='active' AND ends_at>NOW()`,
          [match.id, totalCoins.toString()]
        );
        await client.query(
          `INSERT INTO live_pk_gift_contributions(match_id,gift_event_id,credited_host_id,points)
           VALUES($1,$2,$3,$4)`,
          [match.id, event.rows[0].id, recipientId, totalCoins.toString()]
        );
      }

      await client.query("COMMIT");
      return res.status(201).json({
        message:"Gift sent",event:event.rows[0],total_coins:totalCoins.toString(),
        diamonds_awarded:diamonds.toString()
      });
    } catch (error) {
      await client.query("ROLLBACK").catch(() => {});
      if (error.code === "23505") return fail(res, 409, "This gift request was already processed");
      console.error("Send public live gift:", error.message);
      return fail(res, 500, "Could not send public live gift");
    } finally {
      client.release();
    }
  });

  app.post("/api/public-live/streams/:streamId/report", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    const reason = text(req.body && req.body.reason, 40);
    const details = text(req.body && req.body.details, 1000);
    const reportedUserId = text(req.body && req.body.reported_user_id, 64);
    if (!validId(streamId) || !validId(reportedUserId)) return fail(res, 400, "Invalid report target");
    if (!["harassment","nudity","violence","spam","underage","other"].includes(reason)) return fail(res, 400, "Invalid report reason");
    try {
      if (!(await getStream(streamId))) return fail(res, 404, "Live stream not found");
      const result = await db.query(
        `INSERT INTO live_stream_reports(stream_id,reporter_user_id,reported_user_id,reason,details)
         VALUES($1,$2,$3,$4,$5) RETURNING id,status,created_at`,
        [streamId,req.userId,reportedUserId,reason,details]
      );
      return res.status(201).json({ report: result.rows[0] });
    } catch (error) {
      console.error("Report public live:", error.message);
      return fail(res, 500, "Could not submit report");
    }
  });

  app.post("/api/public-live/streams/:streamId/moderation", authenticateToken, async (req, res) => {
    const streamId = req.params.streamId;
    const targetUserId = text(req.body && req.body.user_id, 64);
    const action = text(req.body && req.body.action, 12);
    const duration = Number(req.body && req.body.duration_seconds || 0);
    if (!validId(streamId) || !validId(targetUserId)) return fail(res, 400, "Invalid moderation target");
    if (!["mute","ban","unmute","unban"].includes(action)) return fail(res, 400, "Invalid moderation action");
    try {
      const stream = await getStream(streamId);
      if (!stream) return fail(res, 404, "Live stream not found");
      if (String(stream.host_user_id)!==String(req.userId)) return fail(res, 403, "Only the host can moderate this live stream");
      if (String(targetUserId)===String(req.userId)) return fail(res, 400, "You cannot moderate yourself");
      if (action==="unmute" || action==="unban") {
        await db.query(
          "UPDATE live_stream_user_moderation SET revoked_at=NOW() WHERE stream_id=$1 AND user_id=$2 AND action=$3 AND revoked_at IS NULL",
          [streamId,targetUserId,action==="unmute"?"mute":"ban"]
        );
      } else {
        const expiresAt = Number.isInteger(duration) && duration>0 && duration<=86400 ? new Date(Date.now()+duration*1000) : null;
        await db.query(
          "INSERT INTO live_stream_user_moderation(stream_id,user_id,action,expires_at,created_by) VALUES($1,$2,$3,$4,$5)",
          [streamId,targetUserId,action,expiresAt,req.userId]
        );
        if (action==="ban" && roomService) {
          try { await roomService.removeParticipant(stream.livekit_room_name,targetUserId); } catch (_) {}
        }
      }
      return res.json({ ok: true, action });
    } catch (error) {
      console.error("Moderate public live:", error.message);
      return fail(res, 500, "Could not update moderation");
    }
  });
};

// BAK LIVE public camera stale-host cleanup deployment trigger
