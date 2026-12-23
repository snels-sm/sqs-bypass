<p align="center">
  <img src="media/logo.png" alt="S3 Bypass Logo" width="120" />
</p>

<h1 align="center">S3 Bypass 🛡️</h1>

<p align="center">
  <strong>S3 Bypass</strong> — это минималистичный и мощный Android VPN-клиент, созданный специально для обхода интернет-цензуры в сетях с блокировками по принципу белых списков (когда весь интернет заблокирован, за исключением нескольких разрешенных доверенных ресурсов).
</p>

<p align="center">
  <img src="media/screenshot.jpg" alt="S3 Bypass App Screenshot 1" width="280" />
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="media/screenshot2.jpg" alt="S3 Bypass App Screenshot 2" width="280" />
</p>

## 📖 Технология

Приложение построено на базе модифицированного ядра **Xray / V2Ray** с поддержкой кастомного протокола передачи данных **`fedarisha`**.

В отличие от большинства VPN-решений, которые обфусцируют трафик при прямом подключении к прокси-серверу, **S3 Bypass вообще не устанавливает прямого соединения с вашим сервером**. 

В качестве транспортного канала используется любое **S3-совместимое объектное хранилище (например, Yandex Object Storage, VK Cloud S3, Selectel S3 и др.)**:
1. **Клиент** упаковывает трафик и записывает его в виде файлов-объектов в S3-корзину (bucket).
2. **Прокси-сервер** считывает эти файлы из корзины, выполняет запросы к целевым сайтам в открытом интернете и загружает ответы обратно в S3.
3. **Клиент** скачивает ответы из корзины и передает их локально приложениям на устройстве.

Поскольку клиент общается исключительно с IP-адресами выбранного S3-хранилища (которые находятся в «белых списках» провайдеров, например, доверенные облачные подсети Yandex, VK или Selectel), цензор видит это как стандартную работу с облачными дисками. Заблокировать такое соединение невозможно без отключения всей критической инфраструктуры этих облачных провайдеров.

Начиная с версии **1.2.0** приложение поддерживает и второй транспорт, **YMQ (Yandex Message Queue)**: тот же принцип «белых списков», но вместо корзины S3 используется пара очередей сообщений, а трафик между клиентом и сервером идёт по протоколу VLESS с шифрованием. Сервер для YMQ собирается из форка **[snels-sm/xray-sqs](https://github.com/snels-sm/xray-sqs)**, а мастер деплоя в приложении умеет выбирать транспорт S3 или YMQ. Подробности в разделе «📬 Транспорт YMQ» ниже.

Подробнее техническая концепция автора описана в статье:
👉 **[Another way to bypass internet censors: White lists (S3)](https://www.linkedin.com/pulse/another-way-bypass-internet-censors-white-lists-vladislav-simonov-arrrf/)** *(Автор: Vladislav Simonov)*.

## 🔌 Конфигурация

* **Готовые профили:** готовые для подключения конфиги можно взять в Telegram-боте 👉 **[@darkbitVPN_bot](https://t.me/darkbitVPN_bot)**.
* **Собственный сервер:** вы также можете развернуть собственный прокси-сервер по инструкции ниже.

---

## 🛠️ Развертывание собственного сервера

Для создания собственного туннеля через S3 вам понадобятся:
1. **VPS-сервер** за пределами зоны блокировок.
2. **Модифицированное ядро Xray-core** с поддержкой протокола `fedarisha`:
   👉 **[Fedarisha/Xray-core-fedarisha](https://github.com/Fedarisha/Xray-core-fedarisha)** (необходимо собрать и запустить на стороне сервера).
3. **S3-совместимое объектное хранилище** (например, Yandex Object Storage, VK Cloud S3, Selectel S3, AWS S3 и др.), чьи домены находятся в «белых списках» вашей сети.

### 1. Подготовка S3-хранилища
* Создайте аккаунт у S3-провайдера.
* Создайте новую корзину (bucket), например `vlt-alpha`.
* Выпустите ключи доступа (`Access Key ID` и `Secret Access Key`).

### 2. Настройка серверной части (VPS)
Запустите на вашем VPS-сервере бинарный файл **[Xray-core-fedarisha](https://github.com/Fedarisha/Xray-core-fedarisha)** с использованием следующего конфигурационного файла (`server_config.json`):

```json
{
  "log": {
    "loglevel": "info"
  },
  "inbounds": [
    {
      "tag": "fedarisha-in",
      "protocol": "fedarisha",
      "settings": {
        "tuning": {
          "idleTimeoutSec": 300,
          "pollIntervalMs": 100,
          "writeIntervalMs": 20,
          "maxFileSizeBytes": 2097152
        },
        "clients": [
          {
            "id": "4",
            "email": "demo-user-4",
            "level": 0
          }
        ],
        "storage": {
          "type": "s3",
          "bucket": "vlt-alpha",
          "prefix": "fedarisha/",
          "sessionsDir": "sessions",
          "region": "ru-msk",
          "endpoint": "https://ENDPOINT_S3_STORAGES.ru",
          "accessKey": "ACCESS_MASTER_STORAGE_KEY",
          "secretKey": "SECRET_MASTER_STORAGE_KEY"
        },
        "webhook": {
          "enabled": true,
          "listen": "0.0.0.0:80",
          "publicUrl": "http://IP_SERVER/webhook",
          "autoSetup": true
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
```

### 3. Настройка клиентской части (Android)
Для подключения через клиент **S3 Bypass** импортируйте JSON-файл конфигурации следующего формата:

```json
{
  "log": {
    "loglevel": "info"
  },
  "inbounds": [
    {
      "tag": "socks-in",
      "listen": "127.0.0.1",
      "port": 10808,
      "protocol": "socks",
      "settings": {
        "auth": "noauth",
        "udp": true
      }
    }
  ],
  "outbounds": [
    {
      "tag": "proxy",
      "protocol": "fedarisha",
      "settings": {
        "storage": {
          "type": "s3",
          "bucket": "vlt-alpha",
          "endpoint": "https://ENDPOINT_S3_STORAGES.ru",
          "region": "ru-msk",
          "prefix": "fedarisha/4/",
          "sessionsDir": "sessions",
          "accessKey": "ACCESS_KEY_USER_S3",
          "secretKey": "SECRET_KEY_USER_S3"
        },
        "tuning": {
          "idleTimeoutSec": 300,
          "pollIntervalMs": 100,
          "writeIntervalMs": 20,
          "maxFileSizeBytes": 2097152
        }
      }
    },
    {
      "tag": "direct",
      "protocol": "freedom",
      "settings": {}
    }
  ]
}
```

Подробное описание концепции и архитектуры решения приведено в [статье автора](https://www.linkedin.com/pulse/another-way-bypass-internet-censors-white-lists-vladislav-simonov-arrrf/).

## 📬 Транспорт YMQ (Yandex Message Queue)

Начиная с версии **1.2.0** в приложении есть второй транспорт, **YMQ**: вместо корзины в S3-хранилище используется пара очередей сообщений в **Yandex Message Queue** (подойдёт и любой SQS-совместимый сервис). Принцип тот же, что и у S3: **S3 Bypass не устанавливает прямого соединения с вашим сервером**, цензор видит только обмен с доверенным доменом `message-queue.api.cloud.yandex.net`. Отличия от S3 перечислены ниже.

* Трафик идёт по протоколу **VLESS с шифрованием** (аутентификация X25519 или ML-KEM-768): содержимое кадров закрыто, даже если сообщения из очереди прочитает кто-то ещё.
* Используются **две очереди**: `up` (клиент пишет, сервер читает) и `down` (сервер пишет, клиент читает). Они должны быть разными.
* Ни клиент, ни сервер не открывают сокетов: `address` и `port` в настройках VLESS служат только именем для логов.
* Серверная часть собирается из форка **[snels-sm/xray-sqs](https://github.com/snels-sm/xray-sqs)** (ветка `sqs-implemetnation`); транспорта `ymq` в Xray-core-fedarisha нет.

### Подготовка YMQ

1. В Yandex Cloud создайте **сервисный аккаунт** и выпустите для него статический ключ доступа (`Access Key ID` и `Secret Access Key`). Эти же ключи попадают в конфиги как `accessKey` и `secretKey`.
2. Назначьте аккаунту роли **`ymq.reader`** и **`ymq.writer`**: они нужны и клиенту, и серверу для чтения и записи очередей.
3. Решите, кто создаёт очереди:
   * **Транспорт сам** (`"provision": "ensure"` в конфиге, значение по умолчанию): достаточно указать **имена** очередей, недостающие будут созданы с нужными атрибутами (время хранения сообщений `retentionSecs`, visibility timeout 30 с, максимальный размер 256 КиБ, long poll 20 с), а у существующих при необходимости поднимется время хранения. Для этого аккаунту нужна роль **`ymq.admin`**; без неё транспорт выдаст ошибку с подсказкой поставить `provision: "off"` и указать URL очередей.
   * **Вы вручную** в консоли: тогда создайте обе очереди заранее, укажите их **полные URL** и поставьте `provision` в `"off"`, чтобы транспорт не пытался их администрировать.
4. Имя очереди: до 80 символов, буквы, цифры, `_` и `-`. Ссылка, содержащая `://`, считается готовым URL и используется как есть.

### Сервер

Ядро собирается из **[snels-sm/xray-sqs](https://github.com/snels-sm/xray-sqs)**, ветка `sqs-implemetnation`, коммит `e60b63aa72a37ae37913d856af565d8a974c1ca7`. Нужен **Go 1.27 или новее**, на более старых версиях репозиторий не собирается.

```bash
git clone https://github.com/snels-sm/xray-sqs.git
cd xray-sqs
git checkout e60b63aa72a37ae37913d856af565d8a974c1ca7
cd main
go build -o /usr/local/bin/xray-ymq -trimpath -ldflags "-s -w"
```

Сгенерируйте пару ключей шифрования:

```bash
/usr/local/bin/xray-ymq vlessenc
```

Команда печатает **две пары**, сначала X25519, затем ML-KEM-768; в каждой строка `"decryption": "..."` для сервера и `"encryption": "..."` для клиента. Возьмите **первую пару из одного запуска** и никогда не смешивайте: строки из разных пар или из разных запусков дают серверу ключ, которым он не расшифрует трафик клиента. Скрипт деплоя в приложении берёт именно первую пару.

Конфигурация сервера (`/usr/local/etc/xray-ymq/config.json`):

```json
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
            "id": "11111111-2222-3333-4444-555555555555"
          }
        ],
        "decryption": "mlkem768x25519plus.native.600s.EAM0AxmPI9eRva5u_f9cQ0FNpjLilIe9M1Uz4xAHVFI"
      },
      "streamSettings": {
        "network": "ymq",
        "ymqSettings": {
          "up": "https://example.invalid/up",
          "down": "https://example.invalid/down",
          "region": "ru-central1",
          "accessKey": "a",
          "secretKey": "b",
          "provision": "ensure",
          "endpoint": "https://message-queue.api.cloud.yandex.net"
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
```

Значения в примере тестовые, ключи и URL очередей замените своими:

* `id` это UUID клиента, тот же, что в профиле на телефоне (новый генерирует команда `xray-ymq uuid`).
* `decryption` это строка `decryption` из вывода `vlessenc`.
* `up` и `down` это имена или URL очередей; `region` это регион YMQ, `endpoint` для Yandex Cloud можно опустить (по умолчанию `https://message-queue.api.cloud.yandex.net`).
* `accessKey` и `secretKey` это ключи сервисного аккаунта.
* `listen` и `port` обязательны для inbound VLESS, но транспорт `ymq` не открывает слушающий порт: сервер читает очередь `up`.

Проверка конфигурации и запуск:

```bash
/usr/local/bin/xray-ymq run -test -config /usr/local/etc/xray-ymq/config.json
/usr/local/bin/xray-ymq run -config /usr/local/etc/xray-ymq/config.json
```

Под systemd сервер запускается отдельным юнитом `/etc/systemd/system/xray-ymq.service`, с тем же содержимым его создаёт скрипт деплоя из приложения:

```ini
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
```

Существующий `xray-fedarisha.service` этот юнит не затрагивает, оба транспорта могут работать на одном VPS.

### Клиент

Профиль для приложения (мастер деплоя сохраняет его как `VPS_ymq_<очередь UP>.json`) имеет такой вид:

```json
{
  "log": {
    "loglevel": "info"
  },
  "dns": {
    "servers": [
      "8.8.8.8",
      "1.1.1.1"
    ]
  },
  "inbounds": [
    {
      "tag": "socks-in",
      "listen": "127.0.0.1",
      "port": 10808,
      "protocol": "socks",
      "settings": {
        "auth": "noauth",
        "udp": true
      }
    },
    {
      "tag": "tun",
      "protocol": "tun",
      "settings": {
        "mtu": 1500,
        "name": "xray0",
        "userLevel": 8
      },
      "sniffing": {
        "enabled": true,
        "destOverride": [
          "http",
          "tls",
          "quic"
        ]
      }
    }
  ],
  "outbounds": [
    {
      "tag": "proxy",
      "protocol": "vless",
      "settings": {
        "address": "203.0.113.10",
        "port": 443,
        "id": "11111111-2222-3333-4444-555555555555",
        "encryption": "mlkem768x25519plus.native.0rtt.U1w8joR8J1fCgvVlxgCz3FWJgKe_BVqoWp5y1B0Plnk",
        "flow": ""
      },
      "streamSettings": {
        "network": "ymq",
        "ymqSettings": {
          "up": "https://example.invalid/up",
          "down": "https://example.invalid/down",
          "region": "ru-central1",
          "accessKey": "a",
          "secretKey": "b",
          "provision": "ensure",
          "endpoint": "https://message-queue.api.cloud.yandex.net"
        }
      }
    },
    {
      "tag": "direct",
      "protocol": "freedom",
      "settings": {}
    }
  ],
  "routing": {
    "domainStrategy": "IPIfNonMatch",
    "rules": [
      {
        "type": "field",
        "domain": [
          "message-queue.api.cloud.yandex.net"
        ],
        "outboundTag": "direct"
      }
    ]
  }
}
```

Значения в примере тестовые: профиль проходит проверку `xray-ymq run -test`, но к реальному серверу не подключится. Что заменить:

* `address` это IP вашего VPS (транспорт `ymq` не использует его для соединения, но поле обязательно), `port` остаётся `443`.
* `id` это UUID из серверного конфига, `encryption` это строка `encryption` из **того же** запуска `vlessenc`, что и `decryption` на сервере.
* `up`, `down`, `accessKey`, `secretKey` это ваши очереди и ключи сервисного аккаунта, те же, что на сервере.
* `region` и `endpoint`: для Yandex Cloud `endpoint` можно опустить, по умолчанию используется `https://message-queue.api.cloud.yandex.net`.
* Правило `routing.rules` с `outboundTag: direct` отправляет обращения к API очередей в обход туннеля, иначе они уйдут в сам туннель. Домен в правиле должен совпадать с `endpoint`.

### Деплой из приложения

Всё вышеперечисленное делает мастер деплоя в приложении, консоль сервера открывать не нужно.

1. **Шаг 1. VPS (SSH):** IP, порт SSH (по умолчанию 22), имя пользователя и пароль. Нужен чистый Ubuntu/Debian с пользователем, у которого есть права root: скрипт ставит пакеты и создаёт службу.
2. **Шаг 2. Транспорт:** выберите **YMQ (очереди сообщений)** и заполните регион (`ru-central1` по умолчанию), endpoint (`https://message-queue.api.cloud.yandex.net` по умолчанию, можно оставить пустым), `Access Key ID` и `Secret Access Key` сервисного аккаунта, а также очереди **UP** и **DOWN** (имя или полный URL, очереди должны быть разными). Если указать имена, у сервисного аккаунта должна быть роль `ymq.admin`; без неё введите URL уже созданных очередей.
3. **Шаг 3. Установка:** приложение подключается по SSH и запускает скрипт, который:
   * при необходимости создаёт swap-файл 2 ГБ (только на голом железе, в контейнере пропускается);
   * ставит `git`, `wget`, `curl`, `build-essential`, `ca-certificates`;
   * проверяет Go: если версия ниже 1.27, скачивает **Go 1.27.5** и заменяет им `/usr/local/go` целиком;
   * собирает `xray-ymq` из `snels-sm/xray-sqs` (коммит `e60b63aa`) в `/usr/local/bin/xray-ymq`;
   * генерирует UUID и **одну** пару `vlessenc`, из которой берёт `encryption` и `decryption` первой пары;
   * пишет `/usr/local/etc/xray-ymq/config.json` (права `640`, владелец `root:xray`) и проверяет его командой `xray-ymq run -test`;
   * создаёт отдельный юнит **`xray-ymq.service`** (пользователь `xray`, `Restart=on-failure`) и запускает его. Существующий `xray-fedarisha.service` скрипт не трогает, оба транспорта могут работать на одном VPS.

По завершении приложение создаёт и делает активным профиль `VPS_ymq_<очередь UP>.json` с `encryption` из вывода скрипта, UUID и ключами, введёнными на шаге 2. Остаётся нажать «Подключить». События транспорта (`ymq`) видны на вкладке «Логи» с пояснениями на русском, а транспорт профиля показан бейджем в списке профилей.

## 🔨 Сборка

### Ядро (libxray.aar)

Ядро Xray с транспортом `ymq` собрано из **[2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite)**, в котором `github.com/xtls/xray-core` заменён на форк **[snels-sm/xray-sqs](https://github.com/snels-sm/xray-sqs)**. Готовая библиотека лежит в `app/libs/libxray.aar`, рядом с ней `app/libs/libxray.aar.provenance.json`, который пишет воркфлоу [`.github/workflows/build-aar.yml`](.github/workflows/build-aar.yml):

| Поле | Что содержит |
| --- | --- |
| `lite_ref` | коммит AndroidLibXrayLite, из которого собрана обёртка |
| `xray_ref` | коммит snels-sm/xray-sqs, подставленный через `go mod edit -replace` |
| `xray_module` | заменяемый модуль, `github.com/xtls/xray-core` |
| `xray_replace_version` | псевдоверсия Go, которую `go mod tidy` записал в `replace` |
| `xray_version` | строка из buildinfo `libgojni.so`: модуль и псевдоверсия реально собранного ядра (`github.com/snels-sm/xray-sqs@v0.0.0-...`). Формата `Xray x.y.z` здесь нет: версия ядра формируется в рантайме |
| `xray_runtime_version_probe` | результат поиска `Xray x.y.z` в строках бинарника, обычно пустой |
| `go`, `x_mobile`, `ndk`, `androidapi`, `target` | версии Go и gomobile, NDK, значение `-androidapi` и целевой ABI (`android/arm64`) |
| `built_at` | время сборки (UTC) |
| `aar_sha256` | SHA-256 файла `libxray.aar` |

Воркфлоу собирает AAR только под `arm64-v8a` (`gomobile bind -androidapi 21 -target=android/arm64`, второй ABI не влезает в лимит GitHub на файл в 100 МБ), помечает сборку `-X core.build=e60b63aa` (первые 8 символов `xray_ref`) и запускается при изменении самого файла воркфлоу на ветках `sqs-implemetnation` и `main`, либо вручную через `workflow_dispatch` с входами `xray_ref` и `lite_ref`, которые переопределяют закреплённые значения. Артефакт `libxray-aar` (файлы `libxray.aar` и `libxray.aar.provenance.json`) попадает в `app/libs/` отдельным коммитом.

### Приложение (APK)

Воркфлоу [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) собирает debug и release APK без подписи на каждый push в `sqs-implemetnation` и `main`, на pull request и вручную (JDK 17, cmdline-tools 14742923, `platforms;android-35`, `build-tools;34.0.0`, `./gradlew --no-daemon assembleDebug assembleRelease`). Артефакты не подписываются и не публикуются, они нужны только для проверки: для установки на устройство собирайте APK локально, иначе отладочная подпись раннера столкнётся с локальной при `adb install -r`.

### Локальная сборка

Нужны JDK 17 и Android SDK (commandline-tools, `platforms;android-35`, `build-tools;34.0.0`); путь к SDK задаётся через `ANDROID_HOME` или `sdk.dir` в `local.properties`. Wrapper Gradle закоммичен, отдельный Gradle не нужен:

```bash
./gradlew assembleDebug
```

Готовый APK лежит в `app/build/outputs/apk/debug/`.

⚠️ **Приложение только 64-битное (arm64-v8a).** Universal-APK не установится на 32-битных устройствах: установщик сообщит об отсутствии подходящего ABI. Это относится и к S3-профилям, и к YMQ.


## 📄 Лицензия

Этот проект распространяется под свободной лицензией **[GNU GPL v3](LICENSE)**. Вы можете свободно копировать, изменять и распространять этот код (в том числе создавать форки) при условии сохранения указания авторства и обязательного сохранения исходного кода открытым (Open Source).

---
*Свободный интернет должен быть доступен каждому.*
