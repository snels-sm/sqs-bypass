#!/bin/bash
# Deploys an xray-ymq server: VLESS with encryption over Yandex Message Queue.
# The app sends this file inside its own `cat << 'EOF' > /tmp/deploy.sh` wrapper,
# so no line here may ever be exactly "EOF"; the heredocs below use unique
# delimiters for that reason.
set -e
exec 2>&1

VLESS_UUID='@@VLESS_UUID@@'
QUEUE_UP='@@QUEUE_UP@@'
QUEUE_DOWN='@@QUEUE_DOWN@@'
REGION='@@REGION@@'
ENDPOINT='@@ENDPOINT@@'
ACCESS_KEY='@@ACCESS_KEY@@'
SECRET_KEY='@@SECRET_KEY@@'

XRAY_SQS_RELEASE='v26.11.9-ymq.1'
XRAY_SQS_RELEASES='https://github.com/snels-sm/xray-sqs/releases/download'
XRAY_BIN=/usr/local/bin/xray-ymq
XRAY_CONF_DIR=/usr/local/etc/xray-ymq
XRAY_UNIT=/etc/systemd/system/xray-ymq.service

echo "=== [1/5] Установка зависимостей ==="
apt-get update -y
apt-get install -y wget ca-certificates unzip

echo "=== [2/5] Загрузка Xray с транспортом ymq (xray-sqs ${XRAY_SQS_RELEASE}) ==="
case "$(uname -m)" in
    x86_64) XRAY_ASSET='linux-64' ;;
    aarch64|arm64) XRAY_ASSET='linux-arm64-v8a' ;;
    *)
        echo "Ошибка: неподдерживаемая архитектура процессора: $(uname -m)"
        exit 1
        ;;
esac
DOWNLOAD_DIR=/tmp/xray-ymq-download
rm -rf "$DOWNLOAD_DIR"
mkdir -p "$DOWNLOAD_DIR"
wget -q "$XRAY_SQS_RELEASES/$XRAY_SQS_RELEASE/Xray-$XRAY_ASSET.zip" -O "$DOWNLOAD_DIR/Xray-$XRAY_ASSET.zip"
wget -q "$XRAY_SQS_RELEASES/$XRAY_SQS_RELEASE/Xray-$XRAY_ASSET.zip.dgst" -O "$DOWNLOAD_DIR/Xray-$XRAY_ASSET.zip.dgst"
EXPECTED_SHA256="$(sed -n 's/^SHA2-256= //p' "$DOWNLOAD_DIR/Xray-$XRAY_ASSET.zip.dgst")"
ACTUAL_SHA256="$(sha256sum "$DOWNLOAD_DIR/Xray-$XRAY_ASSET.zip" | cut -d' ' -f1)"
if [ -z "$EXPECTED_SHA256" ] || [ "$EXPECTED_SHA256" != "$ACTUAL_SHA256" ]; then
    echo "Ошибка: контрольная сумма Xray-$XRAY_ASSET.zip не совпадает с .dgst релиза."
    exit 1
fi
unzip -o -q "$DOWNLOAD_DIR/Xray-$XRAY_ASSET.zip" xray -d "$DOWNLOAD_DIR"
install -m 755 "$DOWNLOAD_DIR/xray" "$XRAY_BIN"
rm -rf "$DOWNLOAD_DIR"
echo "Ядро Xray установлено: $("$XRAY_BIN" version | head -n 1)"

echo "=== [3/5] Генерация пары VLESS encryption/decryption ==="
# vlessenc prints two pairs (X25519, then ML-KEM-768), decryption before
# encryption in each. ENC and DEC must come from one run and one (the first)
# pair; two runs would hand the client a key the server cannot decrypt.
VLESS_RAW="$("$XRAY_BIN" vlessenc)"
VLESS_ENC="$(sed -n 's/^"encryption": "\(.*\)"$/\1/p' <<<"$VLESS_RAW" | head -n 1)"
VLESS_DEC="$(sed -n 's/^"decryption": "\(.*\)"$/\1/p' <<<"$VLESS_RAW" | head -n 1)"
if [[ "$VLESS_ENC" == mlkem768x25519plus.native.0rtt.* && "$VLESS_DEC" == mlkem768x25519plus.native.600s.* ]] \
    && [[ "$VLESS_ENC" != *$'\n'* && "$VLESS_DEC" != *$'\n'* ]]; then
    echo "Пара VLESS encryption/decryption получена (первая пара)."
else
    echo "Ошибка: не удалось получить пару VLESS encryption"
    exit 1
fi

echo "=== [4/5] Создание конфигурации сервера ==="
mkdir -p "$XRAY_CONF_DIR"
ENDPOINT_JSON=""
if [ -n "$ENDPOINT" ]; then
    ENDPOINT_JSON=",\"endpoint\": \"$ENDPOINT\""
fi
cat << YMQ_CONFIG_EOF > "$XRAY_CONF_DIR/config.json"
{
  "log": {
    "loglevel": "info"
  },
  "inbounds": [
    {
      "tag": "ymq-in",
      "listen": "127.0.0.1",
      "port": 443,
      "protocol": "vless",
      "settings": {
        "clients": [
          {
            "id": "$VLESS_UUID"
          }
        ],
        "decryption": "$VLESS_DEC"
      },
      "streamSettings": {
        "network": "ymq",
        "ymqSettings": {
          "up": "$QUEUE_UP",
          "down": "$QUEUE_DOWN",
          "region": "$REGION",
          "accessKey": "$ACCESS_KEY",
          "secretKey": "$SECRET_KEY",
          "provision": "ensure"$ENDPOINT_JSON
        }
      }
    }
  ],
  "outbounds": [
    {
      "tag": "direct",
      "protocol": "freedom",
      "settings": {}
    }
  ]
}
YMQ_CONFIG_EOF
echo "Файл config.json сохранен."

echo "Проверка конфигурации ядром (xray run -test)..."
"$XRAY_BIN" run -test -config "$XRAY_CONF_DIR/config.json"
echo "Конфигурация корректна."

useradd -r -s /usr/sbin/nologin xray || true
chown root:xray "$XRAY_CONF_DIR/config.json"
chmod 640 "$XRAY_CONF_DIR/config.json"

echo "=== [5/5] Создание и запуск системной службы Systemd ==="
cat << 'YMQ_UNIT_EOF' > "$XRAY_UNIT"
[Unit]
Description=Xray YMQ Service (VLESS over Yandex Message Queue)
After=network.target nss-lookup.target

[Service]
Type=simple
User=xray
ExecStart=/usr/local/bin/xray-ymq -config /usr/local/etc/xray-ymq/config.json
Restart=on-failure
RestartSec=5
LimitNPROC=10000
LimitNOFILE=1000000

[Install]
WantedBy=multi-user.target
YMQ_UNIT_EOF

echo "Перезапуск Systemd и старт xray-ymq..."
systemctl daemon-reload
systemctl enable xray-ymq
systemctl restart xray-ymq

echo "Проверка статуса службы..."
sleep 3
if systemctl is-active --quiet xray-ymq; then
    echo "Служба xray-ymq успешно запущена и работает."
    echo "=== VLESS_ENCRYPTION ===$VLESS_ENC"
    echo "=== VLESS_UUID ===$VLESS_UUID"
    echo "=== DEPLOYMENT_SUCCESS ==="
else
    echo "Ошибка: Служба xray-ymq не смогла запуститься."
    systemctl status xray-ymq || true
    journalctl -u xray-ymq -n 40 --no-pager || true
    exit 1
fi
