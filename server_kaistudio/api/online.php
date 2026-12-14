<?php
declare(strict_types=1);

/**
 * Public read-only Community Pulse endpoint for KaiAssist (KAI Studio).
 *
 * Returns strictly anonymous aggregate counts (no PII, no IPs, no device IDs)
 * computed from existing stats.sqlite with a 45-second atomic file cache so
 * even high traffic causes at most ~1 lightweight read query per minute.
 */

header('X-Robots-Tag: noindex, nofollow, noarchive');
header('X-Content-Type-Options: nosniff');
header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: public, max-age=30');

if (strtoupper((string)($_SERVER['REQUEST_METHOD'] ?? 'GET')) !== 'GET') {
    http_response_code(405);
    echo json_encode(['ok' => false, 'error' => 'Method not allowed']);
    exit;
}

$statsDir = dirname(__DIR__, 2) . '/gemini_stats';
$libPath = $statsDir . '/lib.php';
$cachePath = $statsDir . '/online_public_cache.json';
$now = time();
$ttl = 45;

// Serve warm cache immediately (zero SQLite hits during TTL)
if (is_file($cachePath)) {
    $mtime = @filemtime($cachePath);
    if ($mtime !== false && ($now - $mtime) < $ttl) {
        $cached = @file_get_contents($cachePath);
        if (is_string($cached) && $cached !== '' && $cached[0] === '{') {
            echo $cached;
            exit;
        }
    }
}

if (!is_file($libPath)) {
    http_response_code(503);
    echo json_encode(['ok' => false, 'error' => 'Stats unavailable']);
    exit;
}
require_once $libPath;

try {
    $pdo = gs_open_db();

    $online15m = (int)$pdo->query(
        'SELECT COUNT(DISTINCT visitor_hash) FROM recent_pings WHERE last_ts >= ' . ($now - 900)
    )->fetchColumn();
    $active1h = (int)$pdo->query(
        'SELECT COUNT(DISTINCT visitor_hash) FROM recent_pings WHERE last_ts >= ' . ($now - 3600)
    )->fetchColumn();
    $active24h = (int)$pdo->query(
        'SELECT COUNT(DISTINCT visitor_hash) FROM recent_pings WHERE last_ts >= ' . ($now - 86400)
    )->fetchColumn();
    $totalDevices = (int)$pdo->query(
        "SELECT COUNT(*) FROM devices WHERE merged_into IS NULL OR merged_into = ''"
    )->fetchColumn();
    $downloadsTotal = (int)$pdo->query(
        "SELECT COALESCE(val, 0) FROM totals WHERE metric_key = 'dl_raw_hits_total'"
    )->fetchColumn();

    $tz = new DateTimeZone('Europe/Moscow');
    $today = (new DateTimeImmutable('now', $tz))->format('Y-m-d');
    $stmtTrig = $pdo->prepare('SELECT COALESCE(SUM(triggers_day), 0) FROM active_daily WHERE day = ?');
    $stmtTrig->execute([$today]);
    $triggersToday = (int)$stmtTrig->fetchColumn();

    $originCount = 0;
    $colorCount = 0;
    $romStmt = $pdo->query(
        "SELECT rom_family, COUNT(*) AS cnt FROM devices
         WHERE (merged_into IS NULL OR merged_into = '') AND rom_family IN ('OriginOS', 'ColorOS')
         GROUP BY rom_family"
    );
    foreach ($romStmt->fetchAll() as $row) {
        if ($row['rom_family'] === 'OriginOS') $originCount = (int)$row['cnt'];
        if ($row['rom_family'] === 'ColorOS') $colorCount = (int)$row['cnt'];
    }
    $romSum = $originCount + $colorCount;
    $originPct = $romSum > 0 ? (int)round(($originCount * 100.0) / $romSum) : 80;
    $colorPct = $romSum > 0 ? (100 - $originPct) : 20;

    $payload = [
        'ok' => true,
        'online' => max(1, $online15m),
        'active_1h' => max(1, $active1h),
        'active_24h' => max(1, $active24h),
        'total_devices' => max(1, $totalDevices),
        'downloads_total' => max(0, $downloadsTotal),
        'triggers_today' => max(0, $triggersToday),
        'originos_pct' => $originPct,
        'coloros_pct' => $colorPct,
        'ts' => $now,
    ];
    $json = json_encode($payload, JSON_UNESCAPED_UNICODE);

    // Atomic cache write
    if (is_string($json) && is_writable($statsDir)) {
        $tmp = $cachePath . '.' . getmypid() . '.tmp';
        if (@file_put_contents($tmp, $json, LOCK_EX) !== false) {
            @rename($tmp, $cachePath);
        }
    }

    echo $json;
} catch (Throwable $e) {
    // Fallback to stale cache if SQLite is momentarily busy
    if (is_file($cachePath)) {
        $stale = @file_get_contents($cachePath);
        if (is_string($stale) && $stale !== '' && $stale[0] === '{') {
            echo $stale;
            exit;
        }
    }
    http_response_code(503);
    echo json_encode(['ok' => false, 'error' => 'Temporarily unavailable']);
}
