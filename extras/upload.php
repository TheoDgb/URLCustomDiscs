<?php
/**
 * URLCustomDiscs: receives the Java resource pack (resource-pack.hosting: php-upload).
 *
 * 1. Put this file on your web server, e.g. https://example.com/urlcustomdiscs/upload.php
 * 2. Set the same secret here and in config.yml (resource-pack.php-upload.token).
 * 3. Set resource-pack.php-upload.public-url to the URL of URLCustomDiscs.zip next to this file,
 *    e.g. https://example.com/urlcustomdiscs/URLCustomDiscs.zip
 *
 * Big packs: raise upload_max_filesize and post_max_size in php.ini.
 */

$TOKEN = 'change-me';
$TARGET = __DIR__ . '/URLCustomDiscs.zip';

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    http_response_code(405);
    exit('POST only');
}
// Over post_max_size, PHP drops the whole request body: say so instead of "wrong token".
if (empty($_POST) && empty($_FILES) && (int) ($_SERVER['CONTENT_LENGTH'] ?? 0) > 0) {
    http_response_code(413);
    exit('Pack too big for PHP: raise upload_max_filesize and post_max_size in php.ini');
}
if (!hash_equals($TOKEN, (string) ($_POST['token'] ?? ''))) {
    http_response_code(403);
    exit('Wrong token');
}
$error = $_FILES['file']['error'] ?? UPLOAD_ERR_NO_FILE;
if ($error === UPLOAD_ERR_INI_SIZE || $error === UPLOAD_ERR_FORM_SIZE) {
    http_response_code(413);
    exit('Pack too big for PHP: raise upload_max_filesize and post_max_size in php.ini');
}
if ($error !== UPLOAD_ERR_OK) {
    http_response_code(400);
    exit('No file received (upload error ' . $error . ')');
}

// Write next to the target, then replace it in one step: players never download half a file.
$temp = $TARGET . '.tmp';
if (!move_uploaded_file($_FILES['file']['tmp_name'], $temp) || !rename($temp, $TARGET)) {
    http_response_code(500);
    exit('Could not write ' . basename($TARGET));
}
echo 'OK';
