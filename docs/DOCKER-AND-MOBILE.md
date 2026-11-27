# Docker and the Android app

## Docker

Runs the Accounting app with its own MySQL 8. Needs Docker Desktop (or Docker Engine with Compose).

1. Copy `.env.example` to `.env` and set at least `SESSION_SECRET`, `DOCKER_DB_ROOT_PASSWORD` and
   `DOCKER_DB_PASSWORD` (long random values). `APP_PORT` is the port on your machine (default 3000).
2. Start it. The first start creates the tables and the default chart of accounts:

   ```bash
   docker compose up -d --build
   ```

3. Create the first administrator:

   ```bash
   docker compose exec app node user.js create --name "Admin" --email admin@example.com --password "Your-Pass1!"
   ```

4. Open `http://localhost:3000`.

Data lives in two volumes: `db-data` (MySQL) and `app-storage` (backups, receipts, logs). `docker compose down`
keeps them; `docker compose down -v` deletes them. The image includes `mysqldump`, so the Backup page works.
Behind a reverse proxy with HTTPS, set `TRUST_PROXY=1` in `.env`.

## Android app (APK)

`mobile/android` is a small native Android app (Android 8.0 or newer) that opens the Accounting web app full
screen. It keeps you signed in, uploads receipts from the camera or files, prints reports through Android's
print service (or saves them as PDF), saves CSV exports and backups to Downloads, and the back button goes
back a page.

### Install on a phone

1. Copy `DJs-ERP-Accounting.apk` to the phone and open it. Allow "Install unknown apps" for the file manager
   when Android asks.
2. On first start, enter the server address:
   - online: `https://accounting.your-domain.com` (your Hostinger domain);
   - same Wi-Fi as the PC running Docker or Laragon: `http://<PC IP address>:3000` (find it with `ipconfig`;
     Windows Firewall must allow port 3000).
3. To point the app at another server later, long-press the app icon and choose **Change server**.

### Build the APK

Needs the Android SDK (Android Studio) and JDK 17 or newer.

1. `mobile/android/local.properties`: `sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk`
2. `mobile/android/keystore.properties` (never commit it, keep a copy of the keystore safe: updates must be
   signed with the same key):

   ```properties
   storeFile=release.keystore
   storePassword=...
   keyAlias=djserp
   keyPassword=...
   ```

3. Build: `cd mobile/android` then `gradlew assembleRelease`. The APK is
   `app/build/outputs/apk/release/app-release.apk`. Raise `versionCode` in `app/build.gradle` for each update.

If Gradle fails on Windows with "Unable to establish loopback connection", set
`JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:/Users/Public/uds` (create that folder first).
