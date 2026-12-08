<?php
declare(strict_types=1);

/**
 * Opt-in Technical Diagnostics & Ring-Buffered Event Log ingestion endpoint (152-FZ compliant).
 * Accepts strictly non-PII technical snapshots from KaiAssist clients when consent is enabled.
 */

header('X-Robots-Tag: noindex, nofollow, noarchive');
header('X-Content-Type-Options: nosniff');
header('Cache-Control: no-store, no-cache, must-revalidate, private');
header('Content-Type: application/json; charset=utf-8');

if (strtoupper((string)($_SERVER['REQUEST_METHOD'] ?? 'GET')) !== 'POST') {
    http_response_code(405);
    echo json_encode(['ok' => false, 'error' => 'Method not allowed'], JSON_UNESCAPED_UNICODE);
    exit;
}

$libPath = dirname(__DIR__, 2) . '/gemini_stats/lib.php';
if (!is_file($libPath)) {
    http_response_code(503);
    echo json_encode(['ok' => false, 'error' => 'Backend unavailable'], JSON_UNESCAPED_UNICODE);
    exit;
}
require_once $libPath;

$rawBody = file_get_contents('php://input');
if (!is_string($rawBody) || $rawBody === '' || strlen($rawBody) > 32768) {
    http_response_code(400);
    echo json_encode(['ok' => false, 'error' => 'Invalid payload size'], JSON_UNESCAPED_UNICODE);
    exit;
}

$payload = json_decode($rawBody, true);
if (!is_array($payload)) {
    http_response_code(400);
    echo json_encode(['ok' => false, 'error' => 'Malformed JSON'], JSON_UNESCAPED_UNICODE);
    exit;
}

$ip = (string)($_SERVER['REMOTE_ADDR'] ?? '0.0.0.0');
$ua = (string)($_SERVER['HTTP_USER_AGENT'] ?? '');

try {
    $res = gs_record_online_log($payload, $ip, $ua, $_SERVER);
    if (empty($res['ok'])) {
        $code = isset($res['http_code']) ? (int)$res['http_code'] : 400;
        http_response_code($code);
        if ($code === 429) {
            header('Retry-After: 3600');
        }
    }
    echo json_encode($res, JSON_UNESCAPED_UNICODE);
} catch (Throwable $e) {
    http_response_code(500);
    echo json_encode(['ok' => false, 'error' => 'Internal error'], JSON_UNESCAPED_UNICODE);
}
