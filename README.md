<p align="center">
  <img src="media/logo.png" alt="SQS Bypass Logo" width="120" />
</p>

<h1 align="center">SQS Bypass 🛡️</h1>

<p align="center">
  <strong>SQS Bypass</strong> — это минималистичный и мощный Android VPN-клиент, созданный специально для обхода интернет-цензуры в сетях с блокировками по принципу белых списков (когда весь интернет заблокирован, за исключением нескольких разрешенных доверенных ресурсов).
</p>

<p align="center">
  <img src="media/screenshot.jpg" alt="SQS Bypass App Screenshot 1" width="280" />
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="media/screenshot2.jpg" alt="SQS Bypass App Screenshot 2" width="280" />
</p>

## 📖 Технология

Приложение построено на базе модифицированного ядра **Xray / V2Ray** с поддержкой кастомного протокола передачи данных **`fedarisha`**.

В отличие от большинства VPN-решений, которые обфусцируют трафик при прямом подключении к прокси-серверу, **SQS Bypass вообще не устанавливает прямого соединения с вашим сервером**. 

В качестве транспортного канала используется любое **S3-совместимое объектное хранилище (например, Yandex Object Storage, VK Cloud S3, Selectel S3 и др.)**:
1. **Клиент** упаковывает трафик и записывает его в виде файлов-объектов в S3-корзину (bucket).
2. **Прокси-сервер** считывает эти файлы из корзины, выполняет запросы к целевым сайтам в открытом интернете и загружает ответы обратно в S3.
3. **Клиент** скачивает ответы из корзины и передает их локально приложениям на устройстве.

Поскольку клиент общается исключительно с IP-адресами выбранного S3-хранилища (которые находятся в «белых списках» провайдеров, например, доверенные облачные подсети Yandex, VK или Selectel), цензор видит это как стандартную работу с облачными дисками. Заблокировать такое соединение невозможно без отключения всей критической инфраструктуры этих облачных провайдеров.

Подробнее техническая концепция автора описана в статье:
👉 **[Another way to bypass internet censors: White lists (S3)](https://www.linkedin.com/pulse/another-way-bypass-internet-censors-white-lists-vladislav-simonov-arrrf/)** *(Автор: Vladislav Simonov)*.

## 🔌 Конфигурация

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
Для подключения через клиент **SQS Bypass** импортируйте JSON-файл конфигурации следующего формата:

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

## 📬 Транспорт YMQ (Yandex Message Queue)

С версии **1.2.0** приложение поддерживает второй транспорт — **YMQ**: вместо корзины S3 используется пара очередей сообщений в Yandex Message Queue (подойдёт любой SQS-совместимый сервис). Принцип тот же: **SQS Bypass не устанавливает прямого соединения с вашим сервером**, цензор видит только обмен с доверенным доменом `message-queue.api.cloud.yandex.net`.

* Трафик идёт по протоколу **VLESS с шифрованием** (X25519 или ML-KEM-768): содержимое кадров закрыто, даже если сообщения из очереди прочитает кто-то ещё.
* Используются **две разные очереди**: `up` (пишет клиент) и `down` (пишет сервер).
* Серверная часть — форк **[snels-sm/xray-sqs](https://github.com/snels-sm/xray-sqs)**; мастер деплоя в приложении разворачивает её на ваш VPS сам, собирать ничего не нужно.

### Что нужно в Yandex Cloud

1. **Сервисный аккаунт** со статическим ключом доступа (`Access Key ID` и `Secret Access Key`).
2. Роли **`ymq.reader`** и **`ymq.writer`** — для чтения и записи очередей. Если очереди за вас должен создать транспорт, нужна ещё роль **`ymq.admin`**; без неё создайте обе очереди заранее и укажите в мастере их полные URL.

### Деплой из приложения

1. **VPS (SSH):** IP, порт SSH (по умолчанию 22), имя пользователя и пароль. Нужен чистый Ubuntu/Debian с пользователем, у которого есть права root.
2. **Транспорт:** выберите **YMQ (очереди сообщений)**, укажите ключи сервисного аккаунта и очереди **UP** и **DOWN** (имя или полный URL). Регион `ru-central1` и endpoint Yandex Cloud подставляются по умолчанию.
3. **Установка:** приложение подключается по SSH, скачивает готовый Xray с транспортом ymq из [релизов xray-sqs](https://github.com/snels-sm/xray-sqs/releases) (контрольная сумма проверяется), ставит и запускает на сервере отдельную службу `xray-ymq` (существующий `xray-fedarisha` не затрагивается, оба транспорта работают на одном VPS) и создаёт на телефоне профиль `VPS_ymq_<очередь UP>.json`. Остаётся нажать «Подключить».

События транспорта видны на вкладке «Лог» с пояснениями на русском, транспорт профиля показан бейджем в списке профилей.

## 🔨 Сборка

Нужны JDK 17 и Android SDK (`platforms;android-35`, `build-tools;34.0.0`); путь к SDK — через `ANDROID_HOME` или `sdk.dir` в `local.properties`. Wrapper Gradle закоммичен:

```bash
./gradlew assembleDebug
```

Готовый APK лежит в `app/build/outputs/apk/debug/`. Готовые подписанные APK публикуются на странице **Releases**: пуш тега `vX.Y.Z`, совпадающего с `versionName` в `app/build.gradle`, запускает [release.yml](.github/workflows/release.yml). Ядро (`app/libs/libxray.aar`) пересобирается воркфлоу [build-aar.yml](.github/workflows/build-aar.yml), происхождение записано в `app/libs/libxray.aar.provenance.json`; проверочные сборки на каждый push собирает [build-apk.yml](.github/workflows/build-apk.yml).

⚠️ **Приложение только 64-битное (arm64-v8a)** — и для S3-профилей, и для YMQ.
