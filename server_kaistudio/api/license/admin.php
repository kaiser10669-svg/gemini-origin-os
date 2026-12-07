<?php
/**
 * Админ-API для генерации/отзыва ключей (вызывайте из Telegram-бота оплаты ЮKassa или curl).
 * Примеры:
 *   POST /api/license/admin.php  Header: X-Admin-Token: <token>
 *   {"action":"create","count":1,"max_devices":3,"note":"Order #1042"}
 *   {"action":"revoke","key":"KAI-XXXX-XXXX-XXXX"}
 *   {"action":"reset_devices","key":"KAI-XXXX-XXXX-XXXX"}
 *   {"action":"stats"}
 */
declare(strict_types=1);

header('Content-Type: application/json; charset=UTF-8');
$cfg = require __DIR__ . '/config.php';

function admin_out(int $code, array $data): void {
    http_response_code($code);
    echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_PRETTY_PRINT);
    exit;
}

$token = $_SERVER['HTTP_X_ADMIN_TOKEN'] ?? '';
if ($cfg['admin_token'] === 'CHANGE_ME_TO_LONG_RANDOM_SECRET_64_CHARS' || !hash_equals($cfg['admin_token'], $token)) {
    admin_out(403, ['ok' => false, 'message' => 'Forbidden (configure admin_token in config.php)']);
}

$body = json_decode(file_get_contents('php://input') ?: '', true);
if (!is_array($body)) {
    admin_out(400, ['ok' => false, 'message' => 'Invalid JSON']);
}

$dbPath = $cfg['db_path'];
if (!is_dir(dirname($dbPath))) {
    mkdir(dirname($dbPath), 0750, true);
}
$pdo = new PDO('sqlite:' . $dbPath, null, null, [
    PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
    PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
]);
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
');

function gen_key(): string {
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    $groups = [];
    for ($g = 0; $g < 3; $g++) {
        $seg = '';
        for ($i = 0; $i < 4; $i++) {
            $seg .= $alphabet[random_int(0, strlen($alphabet) - 1)];
        }
        $groups[] = $seg;
    }
    return 'KAI-' . implode('-', $groups);
}

$action = (string)($body['action'] ?? '');
if ($action === 'create') {
    $count = max(1, min(100, (int)($body['count'] ?? 1)));
    $maxDev = max(1, min(10, (int)($body['max_devices'] ?? $cfg['default_max_devices'])));
    $expiresAt = max(0, (int)($body['expires_at'] ?? 0));
    $note = substr(trim((string)($body['note'] ?? '')), 0, 128);
    $now = time();
    $created = [];
    $ins = $pdo->prepare('INSERT INTO license_keys (license_key, tier, max_devices, expires_at, revoked, note, created_at) VALUES (?, "pro", ?, ?, 0, ?, ?)');
    for ($i = 0; $i < $count; $i++) {
        $k = gen_key();
        $ins->execute([$k, $maxDev, $expiresAt, $note, $now]);
        $created[] = $k;
    }
    admin_out(200, ['ok' => true, 'keys' => $created]);
} elseif ($action === 'revoke') {
    $k = strtoupper(trim((string)($body['key'] ?? '')));
    $pdo->prepare('UPDATE license_keys SET revoked = 1 WHERE license_key = ?')->execute([$k]);
    admin_out(200, ['ok' => true, 'revoked' => $k]);
} elseif ($action === 'reset_devices') {
    $k = strtoupper(trim((string)($body['key'] ?? '')));
    $pdo->prepare('DELETE FROM activations WHERE license_key = ?')->execute([$k]);
    admin_out(200, ['ok' => true, 'reset' => $k]);
} elseif ($action === 'stats') {
    $keysTotal = (int)$pdo->query('SELECT COUNT(*) FROM license_keys')->fetchColumn();
    $actTotal = (int)$pdo->query('SELECT COUNT(*) FROM activations')->fetchColumn();
    admin_out(200, ['ok' => true, 'keys_total' => $keysTotal, 'activations_total' => $actTotal]);
} else {
    admin_out(400, ['ok' => false, 'message' => 'Unknown action']);
}
