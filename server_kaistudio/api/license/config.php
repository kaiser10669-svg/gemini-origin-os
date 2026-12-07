<?php
/**
 * Конфигурация сервера лицензий KAI Studio (kaistudio.ru).
 * ВАЖНО: храните приватный ключ ECDSA ВНЕ публичной папки web-сервера (выше public_html / www),
 * либо закройте каталог PRIVATE_KEEP_SECRET файлом .htaccess (Deny from all).
 */

return [
    // Путь к приватному ключу ECDSA P-256 (сгенерирован в server_kaistudio/PRIVATE_KEEP_SECRET/)
    'private_key_path' => __DIR__ . '/../../PRIVATE_KEEP_SECRET/kaiser_pro_ec_private.pem',

    // Путь к базе SQLite (создаётся автоматически при первом запросе; закройте .htaccess!)
    'db_path' => __DIR__ . '/data/kaiser_licenses.sqlite',

    // Секретный токен для admin.php (ОБЯЗАТЕЛЬНО замените на длинную случайную строку перед деплоем!)
    'admin_token' => 'CHANGE_ME_TO_LONG_RANDOM_SECRET_64_CHARS',

    // Лимит устройств на 1 лицензионный ключ (рекомендуется 3 — на случай сброса/смены смартфона)
    'default_max_devices' => 3,

    // Папка с ONNX-моделями (используется download_model.php)
    'models_dir' => __DIR__ . '/../../dl',

    // Разрешённые к скачиванию модели (whitelist)
    'allowed_models' => [
        'lama_pro' => [
            'file' => 'kaiser_lama_pro_2025.onnx',
            'sha256' => '7df918ac3921d3daf0aae1d219776cf0dc4e4935f035af81841b40adcf74fdf2',
            'require_pro' => false,
        ],
        'slimsam_enc' => [
            'file' => 'kaiser_slimsam_enc_q.onnx',
            'sha256' => 'cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971',
            'require_pro' => false,
        ],
        'slimsam_dec' => [
            'file' => 'kaiser_slimsam_dec_q.onnx',
            'sha256' => 'cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2',
            'require_pro' => false,
        ],
        'yolox_people' => [
            'file' => 'kaiser_yolox_people_int8.onnx',
            'sha256' => '01a3b0f400b30bc1e45230e991b2e499ab42622485a330021947333fbaf03935',
            'require_pro' => false,
        ],
        'migan_v2' => [
            'file' => 'kaiser_eraser_migan_v2.onnx',
            'sha256' => '6f1f3530a1a2324b19752018ce756088b07973cda8d7d890034ace5c8a48c40b',
            'require_pro' => false,
        ],
    ],
];
