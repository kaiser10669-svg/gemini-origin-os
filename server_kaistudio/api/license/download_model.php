<?php
/**
 * Безопасная раздача ONNX-моделей с поддержкой докачки (HTTP Range).
 * URL: https://kaistudio.ru/api/license/download_model.php?model=migan_v2
 */
declare(strict_types=1);

$cfg = require __DIR__ . '/config.php';
$modelId = (string)($_GET['model'] ?? 'migan_v2');
$allowed = $cfg['allowed_models'] ?? [];

if (!isset($allowed[$modelId])) {
    http_response_code(404);
    header('Content-Type: application/json; charset=UTF-8');
    echo json_encode(['ok' => false, 'message' => 'Model not found']);
    exit;
}

$meta = $allowed[$modelId];
$filePath = rtrim($cfg['models_dir'], '/\\') . DIRECTORY_SEPARATOR . basename($meta['file']);
if (!is_file($filePath) || !is_readable($filePath)) {
    http_response_code(404);
    header('Content-Type: application/json; charset=UTF-8');
    echo json_encode(['ok' => false, 'message' => 'Model file missing on server']);
    exit;
}

$size = filesize($filePath);
$start = 0;
$end = $size - 1;

header('Content-Type: application/octet-stream');
header('Content-Disposition: attachment; filename="' . basename($meta['file']) . '"');
header('Accept-Ranges: bytes');
header('X-Model-SHA256: ' . $meta['sha256']);
header('Cache-Control: public, max-age=86400');

if (isset($_SERVER['HTTP_RANGE']) && preg_match('/^bytes=(\d*)-(\d*)$/', trim((string)$_SERVER['HTTP_RANGE']), $m)
    && ($m[1] !== '' || $m[2] !== '')) {
    if ($m[1] === '') {
        // Suffix range: "bytes=-N" = last N bytes of the file
        $suffixLen = (int)$m[2];
        $rStart = $suffixLen > 0 ? max(0, $size - $suffixLen) : $size;
        $rEnd = $end;
    } else {
        $rStart = (int)$m[1];
        $rEnd = $m[2] !== '' ? (int)$m[2] : $end;
    }
    if ($rStart > $rEnd || $rStart >= $size || $rStart < 0) {
        http_response_code(416);
        header("Content-Range: bytes */$size");
        exit;
    }
    $start = $rStart;
    $end = min($rEnd, $size - 1);
    http_response_code(206);
    header("Content-Range: bytes $start-$end/$size");
}

$length = $end - $start + 1;
header("Content-Length: $length");

$fp = fopen($filePath, 'rb');
if ($fp === false) {
    http_response_code(500);
    exit;
}
fseek($fp, $start);
$bufSize = 65536;
$left = $length;
while ($left > 0 && !feof($fp)) {
    $chunk = fread($fp, min($bufSize, $left));
    if ($chunk === false) {
        break;
    }
    echo $chunk;
    $left -= strlen($chunk);
    if (connection_aborted()) {
        break;
    }
}
fclose($fp);
