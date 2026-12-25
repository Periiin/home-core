-- home-core schema (SQLite)
-- 时间统一存 epoch 毫秒，布尔存 0/1，JSON 存 TEXT

CREATE TABLE IF NOT EXISTS sys_user (
  id            INTEGER PRIMARY KEY AUTOINCREMENT,
  username      TEXT    NOT NULL UNIQUE,
  password_hash TEXT    NOT NULL,
  display_name  TEXT,
  role          TEXT    NOT NULL DEFAULT 'USER',      -- ADMIN / USER
  status        TEXT    NOT NULL DEFAULT 'ACTIVE',    -- ACTIVE / DISABLED
  last_login_at INTEGER,
  created_at    INTEGER NOT NULL,
  updated_at    INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_config (
  key        TEXT PRIMARY KEY,
  value      TEXT,
  updated_at INTEGER
);

CREATE TABLE IF NOT EXISTS audit_log (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id     INTEGER,
  username    TEXT,
  action      TEXT    NOT NULL,
  target_type TEXT,
  target_id   INTEGER,
  detail      TEXT,
  ip          TEXT,
  user_agent  TEXT,
  created_at  INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_audit_time ON audit_log(created_at);
CREATE INDEX IF NOT EXISTS idx_audit_user ON audit_log(user_id, created_at);

CREATE TABLE IF NOT EXISTS room (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  name       TEXT    NOT NULL UNIQUE,
  icon       TEXT,
  sort_order INTEGER NOT NULL DEFAULT 0,
  remark     TEXT,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS device (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  room_id      INTEGER REFERENCES room(id),
  name         TEXT    NOT NULL,
  category     TEXT    NOT NULL DEFAULT 'OTHER',      -- LIGHT / SWITCH / SENSOR / OTHER
  protocol     TEXT    NOT NULL DEFAULT 'MQTT',
  identifier   TEXT    NOT NULL UNIQUE,               -- MQTT topic slug：home/{identifier}/state|set
  state        TEXT,                                  -- 最新状态 JSON
  online       INTEGER NOT NULL DEFAULT 0,
  last_seen_at INTEGER,
  enabled      INTEGER NOT NULL DEFAULT 1,
  remark       TEXT,
  created_at   INTEGER NOT NULL,
  updated_at   INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_device_room ON device(room_id);

CREATE TABLE IF NOT EXISTS camera (
  id                INTEGER PRIMARY KEY AUTOINCREMENT,
  room_id           INTEGER REFERENCES room(id),
  name              TEXT    NOT NULL,
  protocol          TEXT    NOT NULL DEFAULT 'RTSP',
  host              TEXT    NOT NULL,
  port              INTEGER NOT NULL DEFAULT 554,
  path              TEXT    NOT NULL DEFAULT '/',
  username_cipher   TEXT,
  password_cipher   TEXT,
  enabled           INTEGER NOT NULL DEFAULT 1,
  status            TEXT    NOT NULL DEFAULT 'UNKNOWN', -- ONLINE / OFFLINE / UNKNOWN
  last_checked_at   INTEGER,
  remark            TEXT,
  created_at        INTEGER NOT NULL,
  updated_at        INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_camera_room ON camera(room_id);

CREATE TABLE IF NOT EXISTS scene (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  name        TEXT    NOT NULL,
  icon        TEXT,
  description TEXT,
  actions     TEXT    NOT NULL,                       -- JSON: [{deviceId, command}]
  enabled     INTEGER NOT NULL DEFAULT 1,
  last_run_at INTEGER,
  created_at  INTEGER NOT NULL,
  updated_at  INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS xiaomi_device (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  room_id               INTEGER REFERENCES room(id),
  name                  TEXT    NOT NULL,
  model                 TEXT,
  host                  TEXT    NOT NULL,
  token_cipher          TEXT    NOT NULL,
  did                   TEXT,
  firmware              TEXT,
  hardware              TEXT,
  enabled               INTEGER NOT NULL DEFAULT 1,
  poll_interval_seconds INTEGER NOT NULL DEFAULT 15,
  online                INTEGER NOT NULL DEFAULT 0,
  last_seen_at          INTEGER,
  last_poll_at          INTEGER,
  last_error            TEXT,
  spec_model            TEXT,
  spec_json             TEXT,
  state_json            TEXT,
  remark                TEXT,
  created_at            INTEGER NOT NULL,
  updated_at            INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_xiaomi_room ON xiaomi_device(room_id);

CREATE TABLE IF NOT EXISTS xiaomi_credential (
  did          TEXT PRIMARY KEY,                      -- 米家设备 did，用于局域网发现后匹配 token
  name         TEXT,
  model        TEXT,
  mac          TEXT,
  token_cipher TEXT NOT NULL,
  last_ip      TEXT,
  created_at   INTEGER NOT NULL,
  updated_at   INTEGER NOT NULL
);
