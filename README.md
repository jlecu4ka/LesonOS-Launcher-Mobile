# LesonOS Launcher Mobile (Android)

Официальный мобильный Android-лаунчер для экосистемы **LesonOS-MC** (`https://leson-os.online`), построенный на Kotlin + Jetpack Compose с единым неоновым дизайном и полным соответствием протоколам ПК-лаунчера.

## Возможности
- **Единый дизайн и сезонные темы с `leson-os.online`:**
  - Тёмная неоновая палитра (`#050505`, акценты `#FF9800` / `#00E5FF` / `#B388FF`, стеклянные карточки, плавающие сферы, плавные переходы экранов).
  - Сезонные темы строго по датам сайта: Новый год (18 дек – 14 янв), Зима (дек–фев, снег), Весна (мар–май), Осень (сен–ноя), Хэллоуин (20–31 окт), **Лето = стоковая рыжая тема**.
- **Авторизация и Профиль:**
  - Вход через `https://leson-os.online/launcher_auth.php` (2FA Email / TOTP, Offline UUID v3, ранг, баланс LeCoin, аватар).
  - Официальный вход через **Microsoft OAuth** (Xbox Live → XSTS → Minecraft Profile).
  - Вкладка **Профиль**: интерактивный 2D/3D просмотрщик скина (`/skin_api.php`, `/get_avatar.php`), ранг, баланс LeCoin, активность (`/activity_api.php`), быстрые переходы в профиль/магазин/кейсы на сайте.
- **Сервера и запуск MC 26.3 Fabric (без 1.21.11):**
  - Вкладка **Сервера**: только 2 официальных маршрута из `distribution.json` — **Основной (RU — `leson-os.online`)** и **Европа / Global (`eu.leson-os.online`)**.
  - Автоматическая загрузка и MD5-проверка сборки **MC 26.3 Fabric + Fabulously Optimized + Simple Voice Chat 2.6.27**, автогенерация бинарного `servers.dat` с `acceptTextures = 1` для автопринятия `LesonPack`.
  - Интеграция с открытыми Android-движками **ZalithLauncher 2 / MojoLauncher / PojavLauncher**, встроенный полноэкранный сенсорный HUD (`GameSurfaceActivity`) и быстрый вход в **Bedrock Edition (`leson-os.online:19132`)**.
- **6 вкладок:** Играть, Сервера, Профиль, Новости (`rss.xml`), Настройки (RAM, OpenGL/Vulkan/Zink/GL4ES, сенсорное управление, шейдеры Iris), Консоль.

## Локальная сборка и тест на Waydroid / телефоне
```bash
# Сборка универсального APK
./gradlew assembleRelease

# Сборка arm64-v8a APK
./gradlew assembleRelease -PBUILD_ABI=arm64-v8a

# Установка и запуск в Waydroid + на подключённом телефоне/планшете через adb
./scripts/install_android.sh
```

## GitHub Actions Secrets (для релизов и автодеплоя на сайт)
- `SERVER_IP`, `SERVER_USER`, `SSH_PRIVATE_KEY` — SCP-загрузка `LesonOS-Launcher.apk` в `/opt/sites/minecraft/builds/LesonOS-Launcher.apk`.
- Опционально (для постоянной релизной подписи APK): `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
