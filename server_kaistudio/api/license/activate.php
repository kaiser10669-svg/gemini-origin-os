<?php
/**
 * Эндпоинт активации Pro-ключа: POST https://kaistudio.ru/api/license/activate.php
 * Принимает JSON: {"key":"KAI-XXXX-XXXX-XXXX","device_id":"<32-hex>","model":"V2547A","app_ver":"5.2.0"}
 * Возвращает ECDSA P-256 подписанный офлайн-токен {"ok":true,"payload":"...","sig":"..."}
 */
declare(strict_types=1);

header('Content-Type: application/json; charset=UTF-8');
header('X-Content-Type-Options: nosniff');

$cfg = require __DIR__ . '/config.php';

function json_out(int $code, array $data): void {
    http_response_code($code);
    echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

function b64url_encode(string $raw): string {
    return rtrim(strtr(base64_encode($raw), '+/', '-_'), '=');
}

function open_db(string $dbPath): PDO {
    $dir = dirname($dbPath);
    if (!is_dir($dir)) {
        mkdir($dir, 0750, true);
    }
    $pdo = new PDO('sqlite:' . $dbPath, null, null, [
        PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
        PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
    ]);
    $pdo->exec('PRAGMA journal_mode = WAL;');
    $pdo->exec('
        CREATE TABLE IF NOT EXISTS license_keys (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            license_key TEXT NOT NULL UNIQUE,
            tier TEXT NOT NULL DEFAULT "pro",
            max_devices INTEGER NOT NULL DEFAULT 3,
            expires_at INTEGER NOT NULL DEFAULT 0,
            revoked INTEGER NOT NULL DEFAULT 0,
            note TEXT DEFAULT "",
            created_at INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS activations (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            license_key TEXT NOT NULL,
            device_id TEXT NOT NULL,
            device_model TEXT DEFAULT "",
            app_ver TEXT DEFAULT "",
            first_seen INTEGER NOT NULL,
            last_seen INTEGER NOT NULL,
            UNIQUE(license_key, device_id)
        );
        CREATE TABLE IF NOT EXISTS rate_limits (
            ip TEXT NOT NULL,
            ts INTEGER NOT NULL
        );
    ');
    return $pdo;
}

if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') {
    json_out(405, ['ok' => false, 'message' => 'Метод не поддерживается']);
}

$raw = file_get_contents('php://input');
$body = json_decode($raw ?: '', true);
if (!is_array($body)) {
    json_out(400, ['ok' => false, 'message' => 'Неверный формат запроса']);
}

$key = strtoupper(trim((string)($body['key'] ?? '')));
$deviceId = strtolower(trim((string)($body['device_id'] ?? '')));
$model = substr(trim((string)($body['model'] ?? '')), 0, 64);
$appVer = substr(trim((string)($body['app_ver'] ?? '')), 0, 32);

if (!preg_match('/^[A-Z0-9\-]{8,64}$/', $key)) {
    json_out(400, ['ok' => false, 'message' => 'Неверный формат ключа']);
}
if (!preg_match('/^[a-f0-9]{16,64}$/', $deviceId)) {
    json_out(400, ['ok' => false, 'message' => 'Неверный идентификатор устройства']);
}

try {
    $pdo = open_db($cfg['db_path']);

    // Простой rate-limit: не более 20 попыток за 10 минут с одного клиента (храним только суточный SHA-256 хэш, без открытого IP)
    $rawIp = $_SERVER['REMOTE_ADDR'] ?? '0.0.0.0';
    $ipHash = hash('sha256', $rawIp . '|' . gmdate('Y-m-d') . '|' . (string)($cfg['admin_token'] ?? 'kai_rl_salt'));
    $now = time();
    $pdo->prepare('DELETE FROM rate_limits WHERE ts < ?')->execute([$now - 600]);
    $cntStmt = $pdo->prepare('SELECT COUNT(*) FROM rate_limits WHERE ip = ?');
    $cntStmt->execute([$ipHash]);
    if ((int)$cntStmt->fetchColumn() >= 20) {
        json_out(429, ['ok' => false, 'message' => 'Слишком много попыток. Повторите через 10 минут.']);
    }
    $pdo->prepare('INSERT INTO rate_limits (ip, ts) VALUES (?, ?)')->execute([$ipHash, $now]);

    // Поиск ключа
    $stmt = $pdo->prepare('SELECT * FROM license_keys WHERE license_key = ? LIMIT 1');
    $stmt->execute([$key]);
    $row = $stmt->fetch();
    if (!$row) {
        json_out(404, ['ok' => false, 'message' => 'Ключ не найден. Проверьте правильность ввода.']);
    }
    if ((int)$row['revoked'] !== 0) {
        json_out(403, ['ok' => false, 'message' => 'Ключ отозван. Обратитесь в поддержку KAI Studio.']);
    }
    $exp = (int)$row['expires_at'];
    if ($exp > 0 && $now > $exp) {
        json_out(403, ['ok' => false, 'message' => 'Срок действия ключа истёк.']);
    }

    // Проверка привязки устройства
    $devStmt = $pdo->prepare('SELECT id FROM activations WHERE license_key = ? AND device_id = ? LIMIT 1');
    $devStmt->execute([$key, $deviceId]);
    $existing = $devStmt->fetch();

    if ($existing) {
        $pdo->prepare('UPDATE activations SET last_seen = ?, device_model = ?, app_ver = ? WHERE id = ?')
            ->execute([$now, $model, $appVer, $existing['id']]);
    } else {
        $cStmt = $pdo->prepare('SELECT COUNT(*) FROM activations WHERE license_key = ?');
        $cStmt->execute([$key]);
        $usedSlots = (int)$cStmt->fetchColumn();
        $maxDev = max(1, (int)$row['max_devices']);
        if ($usedSlots >= $maxDev) {
            json_out(403, [
                'ok' => false,
                'message' => "Превышен лимит устройств ($usedSlots/$maxDev) для этого ключа. Напишите в поддержку KAI Studio для сброса.",
            ]);
        }
        $pdo->prepare('INSERT INTO activations (license_key, device_id, device_model, app_ver, first_seen, last_seen) VALUES (?, ?, ?, ?, ?, ?)')
            ->execute([$key, $deviceId, $model, $appVer, $now, $now]);
    }

    // Подпись ECDSA P-256 (SHA256withECDSA)
    $privPem = @file_get_contents($cfg['private_key_path']);
    if (!$privPem) {
        json_out(500, ['ok' => false, 'message' => 'Ошибка конфигурации ключа подписи на сервере']);
    }
    $privKey = openssl_pkey_get_private($privPem);
    if (!$privKey) {
        json_out(500, ['ok' => false, 'message' => 'Некорректный ключ подписи на сервере']);
    }

    $payloadArr = [
        'k' => $key,
        'd' => $deviceId,
        't' => (string)$row['tier'],
        'e' => $exp,
        'i' => $now,
        'v' => 1,
    ];
    $payloadJson = json_encode($payloadArr, JSON_UNESCAPED_SLASHES);
    $sigRaw = '';
    if (!openssl_sign($payloadJson, $sigRaw, $privKey, OPENSSL_ALGO_SHA256)) {
        json_out(500, ['ok' => false, 'message' => 'Не удалось подписать лицензию']);
    }

    $cStmt2 = $pdo->prepare('SELECT COUNT(*) FROM activations WHERE license_key = ?');
    $cStmt2->execute([$key]);
    $usedAfter = (int)$cStmt2->fetchColumn();
    $maxDev = max(1, (int)$row['max_devices']);

    json_out(200, [
        'ok' => true,
        'message' => "Pro активирован (устройств: $usedAfter/$maxDev). Работает офлайн.",
        'payload' => b64url_encode($payloadJson),
        'sig' => b64url_encode($sigRaw),
    ]);
} catch (Throwable $e) {
    json_out(500, ['ok' => false, 'message' => 'Внутренняя ошибка сервера лицензий']);
}
