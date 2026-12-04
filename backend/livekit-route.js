const { AccessToken, RoomServiceClient } = require("livekit-server-sdk");

module.exports = function registerLiveKitRoutes(app, db, authenticateToken) {
  const liveKitUrl = process.env.LIVEKIT_URL || "wss://voicenokiraq.duckdns.org";
  const apiKey = process.env.LIVEKIT_API_KEY;
  const apiSecret = process.env.LIVEKIT_API_SECRET;
  const roomService = apiKey && apiSecret ? new RoomServiceClient(liveKitUrl, apiKey, apiSecret) : null;

  // Server-authoritative room session cleanup. Heartbeats are leases, not proof
  // that a participant is alive forever. A 90-second lease allows brief network
  // recovery; the database transaction decides exactly once who loses membership.
  let stalePresenceCleanupRunning = false;
  const cleanupStaleRoomPresence = async () => {
    if (stalePresenceCleanupRunning) return;
    stalePresenceCleanupRunning = true;
    try {
      const candidates = await db.query(
        `SELECT p.room_id,p.user_id
         FROM voice_room_presence p
         JOIN room_members m ON m.room_id=p.room_id AND m.user_id=p.user_id
         WHERE p.last_seen_at < NOW()-INTERVAL '90 seconds'
         ORDER BY p.last_seen_at
         LIMIT 100`
      );

      for (const candidate of candidates.rows) {
        const client = await db.connect();
        let closedRoom = false;
        let removedMember = false;
        try {
          await client.query("BEGIN");
          const lease = await client.query(
            `SELECT last_seen_at FROM voice_room_presence
             WHERE room_id=$1 AND user_id=$2 FOR UPDATE`,
            [candidate.room_id,candidate.user_id]
          );
          if (!lease.rows.length ||
              new Date(lease.rows[0].last_seen_at).getTime() > Date.now()-90_000) {
            await client.query("ROLLBACK");
            continue;
          }

          const room = await client.query(
            "SELECT owner_id,status FROM voice_rooms WHERE id=$1 FOR UPDATE",
            [candidate.room_id]
          );
          if (!room.rows.length || room.rows[0].status !== "active") {
            await client.query("DELETE FROM room_members WHERE room_id=$1 AND user_id=$2",[candidate.room_id,candidate.user_id]);
            await client.query("DELETE FROM voice_room_presence WHERE room_id=$1 AND user_id=$2",[candidate.room_id,candidate.user_id]);
            await client.query("COMMIT");
            continue;
          }

          const isOwner = String(room.rows[0].owner_id) === String(candidate.user_id);
          if (isOwner) {
            await client.query("UPDATE voice_rooms SET status='closed' WHERE id=$1",[candidate.room_id]);
            await client.query("UPDATE voice_room_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1",[candidate.room_id]);
            await client.query("UPDATE voice_room_camera_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1",[candidate.room_id]);
            await client.query("DELETE FROM room_members WHERE room_id=$1",[candidate.room_id]);
            await client.query("DELETE FROM voice_room_presence WHERE room_id=$1",[candidate.room_id]);
            closedRoom = true;
          } else {
            await client.query("UPDATE voice_room_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1 AND user_id=$2",[candidate.room_id,candidate.user_id]);
            await client.query("UPDATE voice_room_camera_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1 AND user_id=$2",[candidate.room_id,candidate.user_id]);
            await client.query("DELETE FROM room_members WHERE room_id=$1 AND user_id=$2",[candidate.room_id,candidate.user_id]);
            await client.query("DELETE FROM voice_room_presence WHERE room_id=$1 AND user_id=$2",[candidate.room_id,candidate.user_id]);
            removedMember = true;
          }
          await client.query("COMMIT");
        } catch (error) {
          try { await client.query("ROLLBACK"); } catch (_) {}
          throw error;
        } finally {
          client.release();
        }

        // LiveKit operations happen after the DB commit and are safe to retry.
        if (roomService && (closedRoom || removedMember)) {
          try {
            if (closedRoom) {
              const participants = await roomService.listParticipants(String(candidate.room_id));
              for (const participant of participants) {
                try { await roomService.removeParticipant(String(candidate.room_id),participant.identity); }
                catch (error) { console.warn("Remove participant from closed room:",error.message); }
              }
            } else {
              try { await roomService.removeParticipant(String(candidate.room_id),String(candidate.user_id)); }
              catch (error) {
                if (!/not found|does not exist|participant/i.test(String(error.message||""))) {
                  console.warn("Remove stale LiveKit participant:",error.message);
                }
              }
            }
          } catch (error) {
            console.warn("LiveKit stale-session cleanup will retry on reconciliation:",error.message);
          }
        }
        if (closedRoom) console.log("Closed room after host lease expired:",String(candidate.room_id));
        else if (removedMember) console.log("Released expired room member:",String(candidate.room_id),String(candidate.user_id));
      }
    } catch (error) {
      console.error("Stale room session cleanup:",error.message);
    } finally {
      stalePresenceCleanupRunning = false;
    }
  };
  const stalePresenceCleanupTimer=setInterval(cleanupStaleRoomPresence,5_000);
  if (typeof stalePresenceCleanupTimer.unref==="function") stalePresenceCleanupTimer.unref();

  // Tables are installed by the privileged deployment migration. The API role
  // only performs normal DML here; it must not need CREATE privileges.
  let schemaReady;
  const ensureVoiceSchema = () => {
    if (!schemaReady) {
      schemaReady = db.query(`
        INSERT INTO voice_room_seats(room_id, seat_number, user_id, assigned_at)
        SELECT id, 1, owner_id, NOW() FROM voice_rooms
        ON CONFLICT (room_id, seat_number) DO NOTHING
      `).catch(error => {
        schemaReady = null;
        throw error;
      });
    }
    return schemaReady;
  };

  async function getRoom(roomId) {
    const result = await db.query(
      `SELECT r.id, r.owner_id, r.status, r.max_members, r.room_mode,
              r.room_background_url, COALESCE(r.room_level_xp,0) AS room_level_xp,
              u.public_id, u.username, p.display_name, p.avatar_url
       FROM voice_rooms r
       JOIN users u ON u.id=r.owner_id
       LEFT JOIN user_profiles p ON p.user_id=u.id
       WHERE r.id=$1 LIMIT 1`,
      [roomId]
    );
    return result.rows[0] || null;
  }

  async function isMember(roomId, userId) {
    const result = await db.query(
      "SELECT 1 FROM room_members WHERE room_id = $1 AND user_id = $2 LIMIT 1",
      [roomId, userId]
    );
    return result.rows.length > 0;
  }

  function validRoomId(value) {
    return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(String(value || ""));
  }


  // Room text chat: members only, newest 50 messages returned in chronological order.
  app.get("/api/voice-rooms/:roomId/messages", authenticateToken, async (req, res) => {
    try {
      const roomId = req.params.roomId;
      if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
      const member = await db.query("SELECT 1 FROM room_members WHERE room_id=$1 AND user_id=$2 LIMIT 1", [roomId, req.userId]);
      if (!member.rows.length) return res.status(403).json({ error: "Join the room first" });
      const result = await db.query(`
        SELECT * FROM (
          SELECT m.id, m.room_id, m.user_id, m.message, m.created_at,
                 COALESCE(p.display_name, u.username) AS display_name, u.username
          FROM voice_room_messages m
          JOIN users u ON u.id = m.user_id
          LEFT JOIN user_profiles p ON p.user_id = u.id
          WHERE m.room_id = $1
          ORDER BY m.id DESC
          LIMIT 50
        ) recent
        ORDER BY id ASC
      `, [roomId]);
      return res.json({ messages: result.rows });
    } catch (error) {
      console.error("List room messages:", error.message);
      return res.status(500).json({ error: "Could not load room messages" });
    }
  });

  app.post("/api/voice-rooms/:roomId/messages", authenticateToken, async (req, res) => {
    try {
      const roomId = req.params.roomId;
      if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
      if (!(await isMember(roomId, req.userId))) return res.status(403).json({ error: "Join the room first" });
      const message = String(req.body && req.body.message || "").trim();
      if (!message || message.length > 500) {
        return res.status(400).json({ error: "Message must contain 1-500 characters" });
      }
      const recent = await db.query(
        "SELECT created_at FROM voice_room_messages WHERE room_id=$1 AND user_id=$2 ORDER BY id DESC LIMIT 1",
        [roomId, req.userId]
      );
      if (recent.rows.length && Date.now() - new Date(recent.rows[0].created_at).getTime() < 700) {
        return res.status(429).json({ error: "Please wait before sending another message" });
      }
      const result = await db.query(
        "INSERT INTO voice_room_messages(room_id,user_id,message) VALUES($1,$2,$3) RETURNING id, room_id, user_id, message, created_at",
        [roomId, req.userId, message]
      );
      const minuteBucket = Math.floor(Date.now() / 60000);
      const credited = await db.query(
        `INSERT INTO voice_room_trend_message_minutes(room_id,user_id,minute_bucket,message_count)
         VALUES($1,$2,$3,1)
         ON CONFLICT(room_id,user_id,minute_bucket) DO UPDATE SET message_count=voice_room_trend_message_minutes.message_count+1
         WHERE voice_room_trend_message_minutes.message_count<10
         RETURNING room_id`,
        [roomId, req.userId, minuteBucket]
      );
      if (credited.rows.length) {
        await db.query(
          "INSERT INTO voice_room_daily_trends(room_id,trend_date,points,message_count) VALUES($1,(NOW() AT TIME ZONE 'Asia/Baghdad')::date,2,1) ON CONFLICT(room_id,trend_date) DO UPDATE SET points=voice_room_daily_trends.points+2,message_count=voice_room_daily_trends.message_count+1,updated_at=NOW()",
          [roomId]
        );
      }
      return res.status(201).json({ message: "Message sent", item: result.rows[0] });
    } catch (error) {
      console.error("Send room message:", error.message);
      return res.status(500).json({ error: "Could not send room message" });
    }
  });

  app.post("/api/voice-rooms/:roomId/trend/heartbeat", authenticateToken, async (req, res) => {
    const roomId=req.params.roomId;
    if(!validRoomId(roomId))return res.status(400).json({error:"Invalid room ID"});
    try {
      if(!(await isMember(roomId,req.userId)) )return res.status(403).json({error:"Join the room first"});
      const seated=await db.query(
        `SELECT 1 FROM voice_room_seats WHERE room_id=$1 AND user_id=$2
         UNION ALL SELECT 1 FROM voice_room_camera_seats WHERE room_id=$1 AND user_id=$2 LIMIT 1`,
        [roomId,req.userId]
      );
      if(!seated.rows.length)return res.json({credited:false,reason:"not_seated"});
      const client=await db.connect();
      try{
        await client.query("BEGIN");
        const d=await client.query("SELECT (NOW() AT TIME ZONE 'Asia/Baghdad')::date AS trend_date");
        const day=d.rows[0].trend_date;
        const prev=await client.query("SELECT last_seen_at FROM voice_room_trend_seat_sessions WHERE room_id=$1 AND user_id=$2 AND trend_date=$3 FOR UPDATE",[roomId,req.userId,day]);
        const now=new Date(),last=prev.rows[0]?new Date(prev.rows[0].last_seen_at):now;
        const seconds=Math.max(0,Math.min(90,Math.floor((now.getTime()-last.getTime())/1000)));
        await client.query(`INSERT INTO voice_room_trend_seat_sessions(room_id,user_id,trend_date,last_seen_at) VALUES($1,$2,$3,NOW())
          ON CONFLICT(room_id,user_id,trend_date) DO UPDATE SET last_seen_at=NOW()`,[roomId,req.userId,day]);
        if(seconds>0)await client.query(`INSERT INTO voice_room_daily_trends(room_id,trend_date,seat_seconds,points)
          VALUES($1,$2,$3,FLOOR($3::numeric/60)*5)
          ON CONFLICT(room_id,trend_date) DO UPDATE SET seat_seconds=voice_room_daily_trends.seat_seconds+$3,
          points=voice_room_daily_trends.points+(FLOOR((voice_room_daily_trends.seat_seconds+$3)/60)-FLOOR(voice_room_daily_trends.seat_seconds/60))*5,updated_at=NOW()`,
          [roomId,day,seconds]);
        await client.query("COMMIT");
        return res.json({credited:seconds>0,seconds});
      }catch(e){await client.query("ROLLBACK");throw e;}finally{client.release();}
    }catch(error){console.error("Room trend heartbeat:",error.message);return res.status(500).json({error:"تعذر تحديث نقاط الترند"});}
  });

  app.get("/api/voice-rooms/trending", authenticateToken, async (req,res)=>{
    try{
      const result=await db.query(`SELECT r.id,r.name,r.image_url,r.room_mode,r.camera_seat_count,
        COALESCE(p.display_name,u.username) AS owner_name,COALESCE(m.member_count,0)::int AS member_count,
        GREATEST(
          0,
          COALESCE(t.points,0) - CASE
            WHEN t.last_gift_at IS NULL THEN 0
            ELSE LEAST(
              COALESCE(t.gift_coins,0)*10,
              FLOOR(GREATEST(0,EXTRACT(EPOCH FROM (NOW()-t.last_gift_at))-5)/3)::bigint
            )
          END
        )::bigint AS trend_points
        FROM voice_rooms r JOIN users u ON u.id=r.owner_id
        LEFT JOIN user_profiles p ON p.user_id=u.id
        LEFT JOIN (SELECT room_id,COUNT(*) AS member_count FROM room_members GROUP BY room_id) m ON m.room_id=r.id
        LEFT JOIN voice_room_daily_trends t ON t.room_id=r.id AND t.trend_date=(NOW() AT TIME ZONE 'Asia/Baghdad')::date
        WHERE r.status='active' ORDER BY COALESCE(t.points,0) DESC,r.created_at DESC LIMIT 50`);
      return res.json({rooms:result.rows});
    }catch(error){console.error("Trending rooms:",error.message);return res.status(500).json({error:"تعذر تحميل بثوث الترند"});}
  });

  // Presence heartbeat: seats are released only after a generous disconnect grace period.
  app.post("/api/voice-rooms/:roomId/presence/heartbeat", authenticateToken, async (req, res) => {
    const roomId = req.params.roomId;
    if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
    try {
      const member = await isMember(roomId, req.userId);
      const room = await getRoom(roomId);
      if (!member || !room || room.status !== "active") {
        return res.status(403).json({ error: "Room membership is no longer active" });
      }
      await db.query(
        `INSERT INTO voice_room_presence(room_id,user_id,last_seen_at)
         VALUES($1,$2,NOW())
         ON CONFLICT(room_id,user_id) DO UPDATE SET last_seen_at=NOW()`,
        [roomId, req.userId]
      );
      return res.json({ ok: true, server_time: new Date().toISOString() });
    } catch (error) {
      console.error("Room presence heartbeat:", error.message);
      return res.status(500).json({ error: "Could not update room presence" });
    }
  });

  app.get("/api/voice-rooms/:roomId/seats", authenticateToken, async (req, res) => {
    try {
      await ensureVoiceSchema();
      // Session expiry is handled centrally by cleanupStaleRoomPresence.
      // This read endpoint must never clear seats without also ending membership
      // and disconnecting the matching LiveKit participant.
      const roomId = req.params.roomId;
      if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
      if (!(await isMember(roomId, req.userId))) return res.status(403).json({ error: "Join the room first" });
      const [seats, hands] = await Promise.all([
        db.query(`
          SELECT s.seat_number, s.user_id, s.is_muted, s.is_locked, s.assigned_at,
                 COALESCE(p.display_name, u.username) AS display_name,
                 p.avatar_url, u.username,
                 COALESCE(ul.total_xp, 0) AS total_xp,
                 si.asset_url AS equipped_frame_url
          FROM voice_room_seats s
          LEFT JOIN users u ON u.id = s.user_id
          LEFT JOIN user_profiles p ON p.user_id = u.id
          LEFT JOIN user_levels ul ON ul.user_id = u.id
          LEFT JOIN user_equipped_items e ON e.user_id = u.id AND e.item_type = 'frame'
          LEFT JOIN user_inventory ui ON ui.user_id=e.user_id AND ui.item_id=e.item_id
            AND (ui.expires_at IS NULL OR ui.expires_at > NOW())
          LEFT JOIN store_items si ON si.item_id = e.item_id AND si.active = TRUE
            AND ui.user_id IS NOT NULL
          WHERE s.room_id = $1 ORDER BY s.seat_number
        `, [roomId]),
        db.query(`
          SELECT h.user_id, COALESCE(p.display_name, u.username) AS display_name,
                 h.requested_at
          FROM voice_room_hand_raises h
          JOIN users u ON u.id = h.user_id
          LEFT JOIN user_profiles p ON p.user_id = u.id
          WHERE h.room_id = $1 ORDER BY h.requested_at
        `, [roomId])
      ]);
      // Room XP is independent from the owner's account level. Credit one XP
      // per completed active room minute, at most once per elapsed minute.
      await db.query(
        `UPDATE voice_rooms
         SET room_level_xp = room_level_xp +
             GREATEST(0, FLOOR(EXTRACT(EPOCH FROM (NOW()-room_level_last_tick_at))/60))::bigint,
             room_level_last_tick_at = NOW()
         WHERE id=$1 AND status='active'
           AND room_level_last_tick_at <= NOW()-INTERVAL '1 minute'`,
        [roomId]
      );
      const room = await getRoom(roomId);
      const roomXp = Math.max(0, Number(room && room.room_level_xp) || 0);
      let roomLevel = 1;
      let roomNextLevelXp = 100;
      while (roomLevel < 100 && roomXp >= roomNextLevelXp) {
        roomLevel += 1;
        roomNextLevelXp = roomLevel * roomLevel * 100;
      }
      const capacity = Math.max(2, Math.min(15, Number(room && room.max_members) || 8));
      const occupied = new Map(seats.rows.map(s => [Number(s.seat_number), s]));
      const activeSeats = Array.from({ length: capacity }, (_, i) =>
        occupied.get(i + 1) || { seat_number: i + 1, user_id: null, is_muted: false, is_locked: false, display_name: null }
      );
      const owner = room ? {
        user_id: room.owner_id,
        public_id: room.public_id,
        username: room.username,
        display_name: room.display_name,
        avatar_url: room.avatar_url
      } : null;
      return res.json({ seats: activeSeats, handRaises: hands.rows, ownerId: room && room.owner_id, owner, backgroundUrl: room && room.room_background_url, roomLevel, roomXp });
    } catch (error) {
      console.error("List voice seats:", error.message);
      return res.status(500).json({ error: "Could not load voice seats" });
    }
  });

  // All current room members, including listeners who are not occupying a voice seat.
  app.get("/api/voice-rooms/:roomId/members", authenticateToken, async (req, res) => {
    try {
      const roomId = req.params.roomId;
      if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
      if (!(await isMember(roomId, req.userId))) return res.status(403).json({ error: "Join the room first" });
      const result = await db.query(`
        SELECT m.user_id, COALESCE(p.display_name, u.username) AS display_name,
               u.username, p.avatar_url, u.public_id,
               (r.owner_id = m.user_id) AS is_owner,
               s.seat_number, COALESCE(s.is_muted, FALSE) AS is_muted
        FROM room_members m
        JOIN users u ON u.id = m.user_id
        LEFT JOIN user_profiles p ON p.user_id = u.id
        LEFT JOIN voice_rooms r ON r.id = m.room_id
        LEFT JOIN voice_room_seats s ON s.room_id = m.room_id AND s.user_id = m.user_id
        WHERE m.room_id = $1
        ORDER BY (r.owner_id = m.user_id) DESC, s.seat_number NULLS LAST, m.user_id ASC
      `, [roomId]);
      return res.json({ members: result.rows, count: result.rows.length });
    } catch (error) {
      console.error("List voice room members:", error.message);
      return res.status(500).json({ error: "Could not load room members" });
    }
  });

  app.post("/api/voice-rooms/:roomId/hand-raise", authenticateToken, async (req, res) => {
    try {
      await ensureVoiceSchema();
      const roomId = req.params.roomId;
      if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
      if (!(await isMember(roomId, req.userId))) return res.status(403).json({ error: "Join the room first" });
      await db.query(
        "INSERT INTO voice_room_hand_raises(room_id,user_id) VALUES($1,$2) ON CONFLICT(room_id,user_id) DO NOTHING",
        [roomId, req.userId]
      );
      return res.json({ message: "Hand raised" });
    } catch (error) {
      console.error("Raise hand:", error.message);
      return res.status(500).json({ error: "Could not raise hand" });
    }
  });

  app.delete("/api/voice-rooms/:roomId/hand-raise", authenticateToken, async (req, res) => {
    try {
      await ensureVoiceSchema();
      await db.query("DELETE FROM voice_room_hand_raises WHERE room_id=$1 AND user_id=$2", [req.params.roomId, req.userId]);
      return res.json({ message: "Hand lowered" });
    } catch (error) {
      console.error("Lower hand:", error.message);
      return res.status(500).json({ error: "Could not lower hand" });
    }
  });

  // A room member may take an available seat for themselves.
  app.post("/api/voice-rooms/:roomId/seats/:seatNumber/claim", authenticateToken, async (req, res) => {
    const client = await db.connect();
    try {
      await ensureVoiceSchema();
      const { roomId, seatNumber } = req.params;
      const seat = Number(seatNumber);
      if (!validRoomId(roomId) || !Number.isInteger(seat) || seat < 1 || seat > 15) {
        return res.status(400).json({ error: "Invalid room or seat" });
      }
      await client.query("BEGIN");
      await client.query("SELECT pg_advisory_xact_lock(hashtext($1))", [roomId]);
      const room = await client.query("SELECT id, owner_id, max_members, room_mode FROM voice_rooms WHERE id=$1 AND status='active' FOR UPDATE", [roomId]);
      if (!room.rows.length) {
        await client.query("ROLLBACK");
        return res.status(404).json({ error: "Room not found" });
      }
      if (room.rows[0].room_mode === "camera" || seat > Number(room.rows[0].max_members || 8)) {
        await client.query("ROLLBACK");
        return res.status(400).json({ error: "Seat is outside this room's audio capacity" });
      }
      if (String(room.rows[0].owner_id || "") === String(req.userId) && seat !== 1) { await client.query("ROLLBACK"); return res.status(403).json({ error: "The room owner must remain on seat 1" }); }
      const member = await client.query("SELECT 1 FROM room_members WHERE room_id=$1 AND user_id=$2", [roomId, req.userId]);
      if (!member.rows.length) {
        await client.query("ROLLBACK");
        return res.status(403).json({ error: "Join the room first" });
      }
      const target = await client.query("SELECT user_id, is_locked FROM voice_room_seats WHERE room_id=$1 AND seat_number=$2 FOR UPDATE", [roomId, seat]);
      if (target.rows.length && target.rows[0].is_locked) { await client.query("ROLLBACK"); return res.status(423).json({ error: "This seat is locked by the room owner" }); }
      if (target.rows.length && target.rows[0].user_id && String(target.rows[0].user_id) !== String(req.userId)) {
        await client.query("ROLLBACK");
        return res.status(409).json({ error: "This seat is already occupied" });
      }
      const current = await client.query("SELECT seat_number FROM voice_room_seats WHERE room_id=$1 AND user_id=$2 LIMIT 1", [roomId, req.userId]);
      if (current.rows.length && Number(current.rows[0].seat_number) !== seat) {
        await client.query("UPDATE voice_room_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1 AND user_id=$2", [roomId, req.userId]);
      }
      await client.query("INSERT INTO voice_room_seats(room_id,seat_number,user_id,is_muted,assigned_at) VALUES($1,$2,$3,FALSE,NOW()) ON CONFLICT(room_id,seat_number) DO UPDATE SET user_id=EXCLUDED.user_id,is_muted=FALSE,assigned_at=NOW()", [roomId, seat, req.userId]);
      await client.query("COMMIT");
      return res.json({ message: "Seat claimed", seatNumber: seat });
    } catch (error) {
      try { await client.query("ROLLBACK"); } catch (_) {}
      console.error("Claim voice seat:", error.message);
      return res.status(500).json({ error: "Could not claim seat" });
    } finally {
      client.release();
    }
  });

  app.post("/api/voice-rooms/:roomId/seats/:seatNumber/assign", authenticateToken, async (req, res) => {
    const client = await db.connect();
    try {
      await ensureVoiceSchema();
      const { roomId, seatNumber } = req.params;
      const seat = Number(seatNumber);
      if (!validRoomId(roomId) || !Number.isInteger(seat) || seat < 1 || seat > 15) {
        return res.status(400).json({ error: "Invalid room or seat" });
      }
      await client.query("BEGIN");
      const roomResult = await client.query("SELECT owner_id, max_members, room_mode FROM voice_rooms WHERE id=$1 AND status='active' FOR UPDATE", [roomId]);
      if (!roomResult.rows.length) {
        await client.query("ROLLBACK");
        return res.status(404).json({ error: "Room not found" });
      }
      if (String(roomResult.rows[0].owner_id) !== String(req.userId)) {
        await client.query("ROLLBACK");
        return res.status(403).json({ error: "Only the room owner can assign seats" });
      }
      if (roomResult.rows[0].room_mode === "camera" || seat > Number(roomResult.rows[0].max_members || 8)) {
        await client.query("ROLLBACK");
        return res.status(400).json({ error: "Seat is outside this room's audio capacity" });
      }
      const targetUserId = req.body && req.body.userId;
      if ((String(targetUserId) === String(roomResult.rows[0].owner_id) && seat !== 1) || (seat === 1 && String(targetUserId) !== String(roomResult.rows[0].owner_id))) { await client.query("ROLLBACK"); return res.status(403).json({ error: "The room owner must remain on seat 1" }); }
      if (!targetUserId || !(await isMember(roomId, targetUserId))) {
        await client.query("ROLLBACK");
        return res.status(400).json({ error: "User must be in the room" });
      }
      // A user may occupy only one seat in a room. Lock and clear any previous
      // assignment before moving them, then replace the requested seat atomically.
      await client.query(
        "UPDATE voice_room_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1 AND user_id=$2 AND seat_number<>$3",
        [roomId, targetUserId, seat]
      );
      await client.query(
        "INSERT INTO voice_room_seats(room_id,seat_number,user_id,assigned_at) VALUES($1,$2,$3,NOW()) ON CONFLICT(room_id,seat_number) DO UPDATE SET user_id=EXCLUDED.user_id,is_muted=FALSE,assigned_at=NOW()",
        [roomId, seat, targetUserId]
      );
      await client.query("DELETE FROM voice_room_hand_raises WHERE room_id=$1 AND user_id=$2", [roomId, targetUserId]);
      await client.query("COMMIT");
      return res.json({ message: "Seat assigned", seatNumber: seat, userId: targetUserId });
    } catch (error) {
      try { await client.query("ROLLBACK"); } catch (_) {}
      console.error("Assign voice seat:", error.message);
      return res.status(500).json({ error: "Could not assign seat" });
    } finally {
      client.release();
    }
  });

  app.delete("/api/voice-rooms/:roomId/seats/:seatNumber", authenticateToken, async (req, res) => {
    try {
      await ensureVoiceSchema();
      const { roomId, seatNumber } = req.params;
      const room = await getRoom(roomId);
      if (!room) return res.status(404).json({ error: "Room not found" });
      const seat = Number(seatNumber);
      if (!Number.isInteger(seat) || seat < 1 || seat > Number(room.max_members || 8)) return res.status(400).json({ error: "Invalid seat" });
      const isOwner = String(room.owner_id) === String(req.userId);
      if (seat === 1) return res.status(403).json({ error: "The host seat cannot be released" });
      // A speaker may leave their own seat; only the owner may release someone else's seat.
      const result = isOwner
        ? await db.query("UPDATE voice_room_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1 AND seat_number=$2 RETURNING seat_number", [roomId, seat])
        : await db.query("UPDATE voice_room_seats SET user_id=NULL,is_muted=FALSE,assigned_at=NULL WHERE room_id=$1 AND seat_number=$2 AND user_id=$3 RETURNING seat_number", [roomId, seat, req.userId]);
      if (!result.rows.length) {
        return res.status(403).json({ error: "You can only leave your own seat; only the room owner can release another speaker" });
      }
      return res.json({ message: "Seat released" });
    } catch (error) {
      console.error("Release voice seat:", error.message);
      return res.status(500).json({ error: "Could not release seat" });
    }
  });

  app.post("/api/voice-rooms/:roomId/seats/:seatNumber/mute", authenticateToken, async (req, res) => {
    try {
      await ensureVoiceSchema();
      const { roomId, seatNumber } = req.params;
      const room = await getRoom(roomId);
      if (!room) return res.status(404).json({ error: "Room not found" });
      const isOwner = String(room.owner_id) === String(req.userId);
      const seat = Number(seatNumber);
      if (!Number.isInteger(seat) || seat < 1 || seat > Number(room.max_members || 8)) return res.status(400).json({ error: "Invalid seat" });
      const muted = Boolean(req.body && req.body.muted);
      // Owners may moderate any occupied seat; speakers may only sync their own mic state.
      const result = isOwner
        ? await db.query("UPDATE voice_room_seats SET is_muted=$3 WHERE room_id=$1 AND seat_number=$2 AND user_id IS NOT NULL RETURNING seat_number", [roomId, seat, muted])
        : await db.query("UPDATE voice_room_seats SET is_muted=$4 WHERE room_id=$1 AND seat_number=$2 AND user_id=$3 RETURNING seat_number", [roomId, seat, req.userId, muted]);
      if (!result.rows.length) return res.status(404).json({ error: "Occupied seat not found" });
      return res.json({ message: muted ? "Speaker muted" : "Speaker unmuted" });
    } catch (error) {
      console.error("Mute voice speaker:", error.message);
      return res.status(500).json({ error: "Could not update mute state" });
    }
  });

  app.post("/api/voice-rooms/:roomId/seats/:seatNumber/lock", authenticateToken, async (req, res) => {
    try {
      const { roomId, seatNumber } = req.params;
      if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
      const room = await getRoom(roomId);
      if (!room) return res.status(404).json({ error: "Room not found" });
      if (String(room.owner_id) !== String(req.userId)) return res.status(403).json({ error: "Only the room owner can lock seats" });
      const seat = Number(seatNumber);
      if (!Number.isInteger(seat) || seat < 2 || seat > Number(room.max_members || 8) || room.room_mode === "camera") return res.status(400).json({ error: "Invalid audio seat" });
      const locked = Boolean(req.body && req.body.locked);
      const result = await db.query(
        "INSERT INTO voice_room_seats(room_id,seat_number,user_id,is_muted,is_locked,assigned_at) VALUES($1,$2,NULL,FALSE,$3,NULL) ON CONFLICT(room_id,seat_number) DO UPDATE SET is_locked=EXCLUDED.is_locked WHERE voice_room_seats.user_id IS NULL RETURNING seat_number,is_locked",
        [roomId, seat, locked]
      );
      if (!result.rows.length) return res.status(409).json({ error: "Release the occupied seat before locking it" });
      return res.json({ message: locked ? "Seat locked" : "Seat unlocked", seatNumber: seat, is_locked: locked });
    } catch (error) {
      console.error("Lock voice seat:", error.message);
      return res.status(500).json({ error: "Could not update seat lock" });
    }
  });

  // Screen sharing is available to every room member, including listeners.
  // A database primary key on room_id enforces one active publisher per room.
  app.get("/api/voice-rooms/:roomId/screen-share", authenticateToken, async (req, res) => {
    const roomId = req.params.roomId;
    if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
    try {
      if (!(await isMember(roomId, req.userId))) return res.status(403).json({ error: "Join the room first" });
      await db.query("DELETE FROM voice_room_screen_shares WHERE room_id=$1 AND last_seen_at < NOW()-INTERVAL '30 seconds'", [roomId]);
      const result = await db.query(
        `SELECT s.user_id, s.started_at, COALESCE(p.display_name,u.username) AS display_name, p.avatar_url
         FROM voice_room_screen_shares s
         JOIN users u ON u.id=s.user_id
         LEFT JOIN user_profiles p ON p.user_id=s.user_id
         WHERE s.room_id=$1 LIMIT 1`,
        [roomId]
      );
      return res.json({ active: result.rows.length > 0, share: result.rows[0] || null });
    } catch (error) {
      console.error("Get room screen share:", error.message);
      return res.status(500).json({ error: "Could not load screen share state" });
    }
  });

  app.post("/api/voice-rooms/:roomId/screen-share/start", authenticateToken, async (req, res) => {
    const roomId = req.params.roomId;
    if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
    const client = await db.connect();
    try {
      await client.query("BEGIN");
      const member = await client.query(
        "SELECT 1 FROM room_members m JOIN voice_rooms r ON r.id=m.room_id WHERE m.room_id=$1 AND m.user_id=$2 AND r.status='active' FOR UPDATE OF r",
        [roomId, req.userId]
      );
      if (!member.rows.length) {
        await client.query("ROLLBACK");
        return res.status(403).json({ error: "Join the room first" });
      }
      await client.query("DELETE FROM voice_room_screen_shares WHERE room_id=$1 AND last_seen_at < NOW()-INTERVAL '30 seconds'", [roomId]);
      const result = await client.query(
        "INSERT INTO voice_room_screen_shares(room_id,user_id,started_at,last_seen_at) VALUES($1,$2,NOW(),NOW()) ON CONFLICT(room_id) DO NOTHING RETURNING room_id,user_id,started_at",
        [roomId, req.userId]
      );
      if (!result.rows.length) {
        const active = await client.query("SELECT user_id FROM voice_room_screen_shares WHERE room_id=$1", [roomId]);
        await client.query("ROLLBACK");
        return res.status(409).json({ error: "يوجد شخص يشارك الشاشة حالياً", active_user_id: active.rows[0]?.user_id || null });
      }
      await client.query("COMMIT");
      return res.status(201).json({ active: true, share: result.rows[0] });
    } catch (error) {
      try { await client.query("ROLLBACK"); } catch (_) {}
      console.error("Start room screen share:", error.message);
      return res.status(500).json({ error: "Could not start screen share" });
    } finally {
      client.release();
    }
  });

  app.post("/api/voice-rooms/:roomId/screen-share/heartbeat", authenticateToken, async (req, res) => {
    const roomId = req.params.roomId;
    if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
    try {
      const result = await db.query(
        "UPDATE voice_room_screen_shares SET last_seen_at=NOW() WHERE room_id=$1 AND user_id=$2 RETURNING room_id",
        [roomId, req.userId]
      );
      if (!result.rows.length) return res.status(404).json({ error: "Screen share lease expired" });
      return res.json({ active: true });
    } catch (error) {
      console.error("Screen share heartbeat:", error.message);
      return res.status(500).json({ error: "Could not update screen share" });
    }
  });

  app.post("/api/voice-rooms/:roomId/screen-share/stop", authenticateToken, async (req, res) => {
    const roomId = req.params.roomId;
    if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
    try {
      const result = await db.query(
        "DELETE FROM voice_room_screen_shares WHERE room_id=$1 AND user_id=$2 RETURNING room_id",
        [roomId, req.userId]
      );
      return res.json({ stopped: result.rows.length > 0 });
    } catch (error) {
      console.error("Stop room screen share:", error.message);
      return res.status(500).json({ error: "Could not stop screen share" });
    }
  });

  app.post("/api/voice-rooms/:roomId/token", authenticateToken, async (req, res) => {
    const roomId = String(req.params.roomId || "");
    if (!validRoomId(roomId)) return res.status(400).json({ error: "Invalid room ID" });
    if (!apiKey || !apiSecret) return res.status(503).json({ error: "LiveKit credentials are not configured" });

    let tokenStage = "schema";
    try {
      await ensureVoiceSchema();
      tokenStage = "membership";
      const membership = await db.query(
        `SELECT r.id, r.owner_id
         FROM voice_rooms r
         JOIN room_members m ON m.room_id = r.id
         WHERE r.id = $1 AND r.status = 'active' AND m.user_id = $2
         LIMIT 1`,
        [roomId, req.userId]
      );
      if (!membership.rows.length) return res.status(403).json({ error: "Join the room before requesting an audio token" });

      tokenStage = "seat";
      const seat = await db.query(
        "SELECT s.seat_number, s.is_muted FROM voice_room_seats s WHERE s.room_id=$1 AND s.user_id=$2 LIMIT 1",
        [roomId, req.userId]
      );
      const isOwner = String(membership.rows[0].owner_id) === String(req.userId);
      const canPublish = isOwner || (seat.rows.length > 0 && !seat.rows[0].is_muted);
      tokenStage = "sign";
      const token = new AccessToken(apiKey, apiSecret, { identity: String(req.userId), ttl: "10m" });
      // Listeners may publish screen_share only. This preserves the existing
      // microphone/camera restrictions while enabling a controlled screen share.
      token.addGrant({
        roomJoin: true,
        room: roomId,
        canPublish: true,
        ...(canPublish ? {} : { canPublishSources: ["screen_share"] }),
        canSubscribe: true,
        canPublishData: canPublish
      });
      const participantToken = await token.toJwt();
      return res.json({ serverUrl: liveKitUrl, participantToken, canPublish });
    } catch (error) {
      console.error("LiveKit token error at " + tokenStage + ":", error.message);
      return res.status(500).json({
        error: "Could not create audio token",
        stage: tokenStage,
        code: error.code || error.name || "UNKNOWN"
      });
    }
  });
};
