-- ============================================================================
-- SyncClip — V6: алгоритм пароля аккаунта приведён к реализации
-- ============================================================================
-- Фактический хешер — PBKDF2-HMAC-SHA256 (server/core/security/Pbkdf2PasswordHasher,
-- 600 000 итераций). V1 объявлял DEFAULT 'argon2id' из раннего дизайна, хотя
-- приложение всегда записывает pbkdf2-sha256 в password_algo. Значение по
-- умолчанию приводим к факту: строка, вставленная без явного алгоритма, не
-- должна врать о схеме хеша.
-- ============================================================================

ALTER TABLE users ALTER COLUMN password_algo SET DEFAULT 'pbkdf2-sha256';

COMMENT ON COLUMN users.password_algo IS
    'Алгоритм хеша пароля аккаунта: pbkdf2-sha256 | bcrypt | firebase.';
COMMENT ON COLUMN users.password_hash IS
    'PBKDF2-HMAC-SHA256 в формате pbkdf2-sha256$iters$salt$hash; legacy BCrypt или marker firebase-auth:<uid>.';
