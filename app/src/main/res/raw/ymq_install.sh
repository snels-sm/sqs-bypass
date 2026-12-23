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

XRAY_SQS_REPO='https://github.com/snels-sm/xray-sqs.git'
XRAY_SQS_COMMIT='e60b63aa72a37ae37913d856af565d8a974c1ca7'
GO_VERSION='1.27.5'
XRAY_BIN=/usr/local/bin/xray-ymq
XRAY_CONF_DIR=/usr/local/etc/xray-ymq
XRAY_UNIT=/etc/systemd/system/xray-ymq.service

echo "=== [1/6] Проверка и настройка SWAP-файла (2GB) ==="
# swapon is forbidden inside a container (the QA target), so swap is bare-metal only.
CONTAINER_VIRT="$(systemd-detect-virt --container 2>/dev/null || true)"
if [ "$CONTAINER_VIRT" = "none" ]; then
    if [ ! -f /swapfile ]; then
        echo "SWAP не найден. Создаем /swapfile для предотвращения сбоев компиляции..."
        fallocate -l 2G /swapfile || dd if=/dev/zero of=/swapfile bs=1M count=2048
        chmod 600 /swapfile
        mkswap /swapfile
        swapon /swapfile
        echo '/swapfile none swap sw 0 0' >> /etc/fstab
        echo "SWAP успешно подключен."
    else
        echo "SWAP-файл уже существует."
    fi
else
    echo "SWAP пропущен (контейнер: ${CONTAINER_VIRT:-не определён})"
fi

echo "=== [2/6] Обновление менеджера пакетов и установка зависимостей ==="
apt-get update -y
apt-get install -y git wget curl build-essential ca-certificates

echo "=== [3/6] Проверка Go (нужна версия >= 1.27) ==="
NEED_GO=true
if command -v go > /dev/null 2>&1; then
    echo "Найден установленный Go: $(go version)"
    # awk exits 0 when the toolchain is >= 1.27 (major > 1, or major 1 and minor >= 27).
    if go version | awk '{ v = $3; sub(/^go/, "", v); split(v, p, /[^0-9]/); exit !(p[1] > 1 || (p[1] == 1 && p[2] >= 27)) }'; then
        echo "Версия Go достаточно новая (>= 1.27)."
        NEED_GO=false
    else
        echo "Версия Go устарела (нужна >= 1.27)."
    fi
fi

if [ "$NEED_GO" = "true" ]; then
    echo "Скачиваем и устанавливаем Go ${GO_VERSION}..."
    wget -q "https://go.dev/dl/go${GO_VERSION}.linux-amd64.tar.gz" -O /tmp/go.tar.gz
    rm -rf /usr/local/go
    tar -C /usr/local -xzf /tmp/go.tar.gz
    rm -f /tmp/go.tar.gz
fi

export PATH=/usr/local/go/bin:$PATH
echo "Используется Go: $(go version)"

echo "=== [4/6] Сборка Xray с транспортом ymq (xray-sqs) ==="
rm -rf /tmp/xray-build
echo "Клонирование репозитория snels-sm/xray-sqs..."
git clone "$XRAY_SQS_REPO" /tmp/xray-build
cd /tmp/xray-build
git checkout "$XRAY_SQS_COMMIT"
cd main
echo "Запуск компиляции (это может занять несколько минут)..."
go build -o "$XRAY_BIN" -trimpath -ldflags "-s -w"
chmod +x "$XRAY_BIN"
echo "Ядро Xray успешно скомпилировано: $("$XRAY_BIN" version | head -n 1)"

echo "Генерация пары VLESS encryption/decryption..."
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

echo "=== [5/6] Создание конфигурации сервера ==="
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

echo "=== [6/6] Создание и запуск системной службы Systemd ==="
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
