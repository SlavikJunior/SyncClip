# Firebase JWKS test fixture

`key.pem` / `cert.pem` — самоподписанный RSA-ключ и сертификат, сгенерированные
только для `FirebaseAuthTest`. Тест поднимает локальный JWKS-сервер с этим
сертификатом и подписывает им ID token, чтобы проверить `POST /v1/auth/firebase`
без настоящего Firebase-проекта.

Это не секрет и не имеет доступа к Firebase: CN=`firebase-test`, срок действия
ограничен, ключ нигде кроме тестов не используется. Настоящий service-account
лежит в `syncclip-backend/secrets/fcm.json` (в git не входит).
