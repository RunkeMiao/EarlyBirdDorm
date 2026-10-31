#!/usr/bin/env node
/**
 * 早八连坐 · 联机服务端（零依赖 Node，纯标准库）
 *
 * 本地运行：  node server/server.js          （默认 0.0.0.0:8787，局域网可访问）
 * 迁移到 VPS： 直接拷贝本目录到服务器，node server.js 即可；
 *             上线前必须加 TLS（推荐 nginx 反代 + 证书），当前明文 HTTP 仅限局域网测试。
 *
 * 持久化：server/data.json（JSON 文件，宿舍规模数据量足够；后续可无痛换 SQLite）
 * 认证：  Bearer Token（注册/登录时签发，随 data.json 持久化）
 * 实时：  SSE（GET /api/dorms/:id/events），命令走 REST
 */

const http = require("http");
const crypto = require("crypto");
const fs = require("fs");
const path = require("path");
const { URL } = require("url");

const PORT = process.env.PORT || 8787;
const DATA_FILE = path.join(__dirname, "data.json");

// ============ 存储 ============

let data = {
  users: {},          // id -> {id, username, nickname, passwordHash, createdAt}
  dorms: {},          // id -> {id, name, inviteCode, ownerId, createdAt}
  members: {},        // dormId -> [{userId, nickname, isOwner, joinedAt}]
  tokens: {},         // token -> userId
  alarms: {},         // dormId -> [alarm...]
  confirmations: {},  // dormId -> [{userId, round, date, confirmedAt}]
};

if (fs.existsSync(DATA_FILE)) {
  try {
    data = Object.assign(data, JSON.parse(fs.readFileSync(DATA_FILE, "utf8")));
  } catch (e) {
    console.error("data.json 解析失败，使用空数据启动:", e.message);
  }
}

function save() {
  fs.writeFileSync(DATA_FILE, JSON.stringify(data, null, 2));
}

// ============ 工具 ============

const INVITE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function newInviteCode() {
  let s = "";
  for (let i = 0; i < 6; i++) {
    s += INVITE_CHARS[Math.floor(Math.random() * INVITE_CHARS.length)];
  }
  return s;
}

function json(res, code, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(code, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  });
  res.end(body);
}

function fail(res, code, message) {
  json(res, code, { error: message });
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => {
      try {
        const raw = Buffer.concat(chunks).toString("utf8");
        resolve(raw ? JSON.parse(raw) : {});
      } catch (e) {
        reject(e);
      }
    });
    req.on("error", reject);
  });
}

function auth(req) {
  const header = req.headers["authorization"] || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  const userId = data.tokens[token];
  return userId ? { userId, token } : null;
}

function publicUser(u) {
  return { id: u.id, username: u.username, nickname: u.nickname };
}

function membersOf(dormId) {
  return data.members[dormId] || [];
}

function memberNamesake(dormId, userId) {
  return membersOf(dormId).find((m) => m.userId === userId);
}

// ============ SSE 广播 ============

const sseClients = new Map(); // dormId -> Set<ServerResponse>

function broadcast(dormId, event, payload) {
  const set = sseClients.get(dormId);
  if (!set) return;
  const message = `event: ${event}\ndata: ${JSON.stringify(payload)}\n\n`;
  for (const res of set) {
    try {
      res.write(message);
    } catch (e) {
      /* 连接已断开，on close 时清理 */
    }
  }
}

// ============ 路由 ============

async function handle(req, res) {
  const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
  const p = url.pathname;
  const method = req.method;

  if (method === "OPTIONS") {
    return json(res, 204, {});
  }

  // ---- 健康检查 ----
  if (method === "GET" && p === "/api/health") {
    return json(res, 200, { ok: true, users: Object.keys(data.users).length });
  }

  // ---- 注册 ----
  if (method === "POST" && p === "/api/register") {
    const b = await readBody(req);
    const username = String(b.username || "").trim();
    const nickname = String(b.nickname || "").trim();
    const passwordHash = String(b.passwordHash || "");
    if (username.length < 3 || username.length > 20) {
      return fail(res, 400, "用户名需 3-20 个字符");
    }
    if (!nickname) return fail(res, 400, "请填写昵称");
    if (!passwordHash) return fail(res, 400, "请填写密码");
    if (Object.values(data.users).some((u) => u.username === username)) {
      return fail(res, 409, "该用户名已被注册");
    }
    const user = {
      id: crypto.randomUUID(),
      username,
      nickname,
      passwordHash,
      createdAt: Date.now(),
    };
    data.users[user.id] = user;
    const token = crypto.randomBytes(24).toString("hex");
    data.tokens[token] = user.id;
    save();
    console.log(`[register] ${username} -> ${user.id}`);
    return json(res, 200, { user: publicUser(user), token });
  }

  // ---- 登录 ----
  if (method === "POST" && p === "/api/login") {
    const b = await readBody(req);
    const username = String(b.username || "").trim();
    const passwordHash = String(b.passwordHash || "");
    const user = Object.values(data.users).find((u) => u.username === username);
    if (!user || user.passwordHash !== passwordHash) {
      return fail(res, 401, "用户名或密码错误");
    }
    const token = crypto.randomBytes(24).toString("hex");
    data.tokens[token] = user.id;
    save();
    console.log(`[login] ${username}`);
    return json(res, 200, { user: publicUser(user), token });
  }

  // ---- 以下接口均需登录 ----
  const who = auth(req);
  if (!who) return fail(res, 401, "未登录或登录已过期");
  const me = data.users[who.userId];
  if (!me) return fail(res, 401, "账号不存在");

  // ---- 我的账号 + 我的宿舍 ----
  if (method === "GET" && p === "/api/me") {
    // 取最早加入的宿舍（与客户端 LocalApi 语义一致）
    const myDorms = Object.keys(data.members).filter((d) =>
      membersOf(d).some((m) => m.userId === who.userId)
    );
    let dorm = null;
    let members = [];
    if (myDorms.length > 0) {
      myDorms.sort(
        (a, b) =>
          (memberNamesake(a, who.userId) || {}).joinedAt -
          (memberNamesake(b, who.userId) || {}).joinedAt
      );
      const dormId = myDorms[0];
      dorm = data.dorms[dormId] || null;
      members = membersOf(dormId);
    }
    return json(res, 200, { user: publicUser(me), dorm, members });
  }

  // ---- 创建宿舍 ----
  if (method === "POST" && p === "/api/dorms") {
    const b = await readBody(req);
    const name = String(b.name || "").trim();
    if (!name) return fail(res, 400, "请填写宿舍名称");
    if (name.length > 30) return fail(res, 400, "宿舍名称过长");
    let code = newInviteCode();
    while (Object.values(data.dorms).some((d) => d.inviteCode === code)) {
      code = newInviteCode();
    }
    const dorm = {
      id: crypto.randomUUID(),
      name,
      inviteCode: code,
      ownerId: who.userId,
      createdAt: Date.now(),
    };
    data.dorms[dorm.id] = dorm;
    data.members[dorm.id] = [
      {
        userId: who.userId,
        nickname: me.nickname,
        isOwner: true,
        joinedAt: Date.now(),
      },
    ];
    data.alarms[dorm.id] = data.alarms[dorm.id] || [];
    data.confirmations[dorm.id] = data.confirmations[dorm.id] || [];
    save();
    console.log(`[createDorm] ${name} ${code} by ${me.username}`);
    return json(res, 200, { dorm, members: membersOf(dorm.id) });
  }

  // ---- 凭邀请码加入 ----
  if (method === "POST" && p === "/api/dorms/join") {
    const b = await readBody(req);
    const code = String(b.inviteCode || "").trim().toUpperCase();
    if (code.length !== 6) return fail(res, 400, "邀请码为 6 位字符");
    const dorm = Object.values(data.dorms).find((d) => d.inviteCode === code);
    if (!dorm) return fail(res, 404, "邀请码无效或宿舍不存在");
    if (memberNamesake(dorm.id, who.userId)) {
      return fail(res, 409, "你已在该宿舍中");
    }
    const member = {
      userId: who.userId,
      nickname: me.nickname,
      isOwner: false,
      joinedAt: Date.now(),
    };
    data.members[dorm.id] = membersOf(dorm.id).concat(member);
    save();
    broadcast(dorm.id, "member_joined", { member, members: membersOf(dorm.id) });
    console.log(`[joinDorm] ${me.username} -> ${dorm.name}`);
    return json(res, 200, { dorm, members: membersOf(dorm.id) });
  }

  // ---- 退出宿舍 ----
  if (method === "POST" && p === "/api/dorms/leave") {
    const myDorms = Object.keys(data.members).filter((d) =>
      membersOf(d).some((m) => m.userId === who.userId)
    );
    if (myDorms.length === 0) return fail(res, 404, "你还没有加入宿舍");
    const dormId = myDorms[0];
    data.members[dormId] = membersOf(dormId).filter(
      (m) => m.userId !== who.userId
    );
    const rest = membersOf(dormId);
    const dorm = data.dorms[dormId];
    if (rest.length === 0) {
      delete data.dorms[dormId];
      delete data.members[dormId];
      delete data.alarms[dormId];
      delete data.confirmations[dormId];
      console.log(`[leaveDorm] ${dorm ? dorm.name : dormId} 解散`);
    } else if (dorm && dorm.ownerId === who.userId) {
      // 房主退出：最早加入的成员接任
      const next = rest.slice().sort((a, b) => a.joinedAt - b.joinedAt)[0];
      dorm.ownerId = next.userId;
      next.isOwner = true;
      broadcast(dormId, "member_left", {
        userId: who.userId,
        members: rest,
        ownerId: next.userId,
      });
    } else {
      broadcast(dormId, "member_left", {
        userId: who.userId,
        members: rest,
        ownerId: dorm ? dorm.ownerId : null,
      });
    }
    save();
    return json(res, 200, { ok: true });
  }

  // ---- 宿舍信息 ----
  const dormMatch = p.match(/^\/api\/dorms\/([0-9a-fA-F-]+)$/);
  if (method === "GET" && dormMatch) {
    const dorm = data.dorms[dormMatch[1]];
    if (!dorm) return fail(res, 404, "宿舍不存在");
    return json(res, 200, { dorm, members: membersOf(dorm.id) });
  }

  // ---- 闹钟同步 ----
  const alarmMatch = p.match(/^\/api\/dorms\/([0-9a-fA-F-]+)\/alarms$/);
  if (alarmMatch) {
    const dormId = alarmMatch[1];
    if (!data.dorms[dormId]) return fail(res, 404, "宿舍不存在");
    if (method === "GET") {
      return json(res, 200, { alarms: data.alarms[dormId] || [] });
    }
    if (method === "POST") {
      const b = await readBody(req);
      const alarms = Array.isArray(b.alarms) ? b.alarms : [];
      data.alarms[dormId] = alarms;
      save();
      broadcast(dormId, "alarms_changed", { alarms });
      console.log(`[alarms] ${dormId} 同步 ${alarms.length} 条`);
      return json(res, 200, { ok: true });
    }
  }

  // ---- 确认事件（连坐） ----
  const confirmMatch = p.match(/^\/api\/dorms\/([0-9a-fA-F-]+)\/confirmations$/);
  if (confirmMatch) {
    const dormId = confirmMatch[1];
    if (!data.dorms[dormId]) return fail(res, 404, "宿舍不存在");
    if (method === "GET") {
      return json(res, 200, { confirmations: data.confirmations[dormId] || [] });
    }
    if (method === "POST") {
      const b = await readBody(req);
      const event = {
        userId: who.userId,
        round: Number(b.round) || 1,
        date: String(b.date || ""),
        confirmedAt: Date.now(),
      };
      data.confirmations[dormId] = (data.confirmations[dormId] || []).concat(event);
      save();
      broadcast(dormId, "confirmed", event);
      console.log(`[confirm] ${me.username} round=${event.round} date=${event.date}`);
      return json(res, 200, { ok: true });
    }
  }

  // ---- SSE 事件流 ----
  const eventsMatch = p.match(/^\/api\/dorms\/([0-9a-fA-F-]+)\/events$/);
  if (method === "GET" && eventsMatch) {
    const dormId = eventsMatch[1];
    if (!data.dorms[dormId]) return fail(res, 404, "宿舍不存在");
    res.writeHead(200, {
      "Content-Type": "text/event-stream; charset=utf-8",
      "Cache-Control": "no-cache",
      Connection: "keep-alive",
      "Access-Control-Allow-Origin": "*",
    });
    res.write(`event: hello\ndata: ${JSON.stringify({ dormId })}\n\n`);
    if (!sseClients.has(dormId)) sseClients.set(dormId, new Set());
    sseClients.get(dormId).add(res);
    console.log(`[sse] + ${dormId} (在线 ${sseClients.get(dormId).size})`);
    const heartbeat = setInterval(() => {
      try {
        res.write(": ping\n\n");
      } catch (e) {
        /* ignore */
      }
    }, 25000);
    req.on("close", () => {
      clearInterval(heartbeat);
      const set = sseClients.get(dormId);
      if (set) {
        set.delete(res);
        console.log(`[sse] - ${dormId} (在线 ${set.size})`);
      }
    });
    return;
  }

  return fail(res, 404, "接口不存在");
}

// ============ 启动 ============

const server = http.createServer((req, res) => {
  handle(req, res).catch((e) => {
    console.error("[error]", e.message);
    if (!res.headersSent) fail(res, 500, "服务器内部错误");
  });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`早八连坐服务端已启动: http://0.0.0.0:${PORT}`);
  console.log(`数据文件: ${DATA_FILE}`);
  console.log(`局域网访问: http://<本机IP>:${PORT}/api/health`);
});
